package com.example.data

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class FirebaseAuthManager(private val context: Context) {
    private val credentialManager = CredentialManager.create(context)

    fun isConfigured(): Boolean = FirebaseEnvironmentConfig.isFirebaseConfigured(context)

    fun attemptAutoSignIn(
        scope: CoroutineScope,
        onAuthSuccess: () -> Unit,
        onUnauthenticated: () -> Unit
    ) {
        if (!isConfigured()) {
            onUnauthenticated()
            return
        }
        val auth = Firebase.auth
        if (auth.currentUser != null) {
            onAuthSuccess()
            return
        }
        val clientId = FirebaseEnvironmentConfig.resolveWebClientId(context) ?: run {
            onUnauthenticated()
            return
        }
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        scope.launch {
            try {
                val cred = credentialManager.getCredential(context, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (_: Exception) {
                onUnauthenticated()
            }
        }
    }

    fun signInWithGoogleInteractive(
        activityContext: Context,
        scope: CoroutineScope,
        onAuthSuccess: () -> Unit,
        onAuthCancelled: () -> Unit,
        onAuthError: (String) -> Unit
    ) {
        val clientId = FirebaseEnvironmentConfig.resolveWebClientId(context)
        if (!isConfigured() || clientId == null) {
            onAuthError("Firebase Google Sign-In not provisioned yet (google-services.json pending).")
            return
        }
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()
        scope.launch {
            try {
                val activity = activityContext as? Activity
                    ?: throw IllegalStateException("Activity context required for Google Sign-In")
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    onAuthSuccess()
                } else {
                    onAuthError("Unexpected credential type")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
                onAuthCancelled()
            } catch (e: Exception) {
                Log.e("Auth", "Google Sign-In failed", e)
                onAuthError(e.localizedMessage ?: "Sign in failed")
            }
        }
    }

    fun signOut(scope: CoroutineScope, onComplete: () -> Unit = {}) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w("Auth", "Failed to clear credential state: ${e.message}")
                } finally {
                    if (isConfigured()) {
                        Firebase.auth.signOut()
                    }
                    onComplete()
                }
            }
        }
    }
}

class FirestoreSyncRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth?
) {
    companion object {
        fun create(context: Context): FirestoreSyncRepository {
            val dbId = FirebaseEnvironmentConfig.resolveFirestoreDatabaseId(context)
            return if (FirebaseEnvironmentConfig.isFirebaseConfigured(context) && dbId != null) {
                FirestoreSyncRepository(
                    db = FirebaseFirestore.getInstance(dbId),
                    auth = Firebase.auth
                )
            } else {
                FirestoreSyncRepository(null, null)
            }
        }
    }

    private fun requireUserId(): String =
        auth?.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeActiveRooms(): Flow<List<CloudMatchRoom>> = flow {
        val firestore = db ?: run { emit(emptyList()); return@flow }
        requireUserId()
        emitAll(
            firestore.collection("rooms")
                .whereIn("status", listOf("WAITING", "ACTIVE"))
                .snapshots()
                .map { snap -> snap.toObjects(CloudMatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { err ->
                    val fe = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && err is CancellationException) throw err
                    if (fe != null) handleFirestoreError(fe, OperationType.LIST, "rooms")
                    throw err
                }
        )
    }

    fun observeLeaderboard(): Flow<List<CloudLeaderboardEntry>> = flow {
        val firestore = db ?: run { emit(emptyList()); return@flow }
        requireUserId()
        emitAll(
            firestore.collection("leaderboard")
                .orderBy("highScore", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snap -> snap.toObjects(CloudLeaderboardEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { err ->
                    val fe = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && err is CancellationException) throw err
                    if (fe != null) handleFirestoreError(fe, OperationType.LIST, "leaderboard")
                    throw err
                }
        )
    }

    suspend fun syncMatchOutcome(
        callsign: String,
        arena: String,
        mode: String,
        aircraft: String,
        team: String,
        kills: Int,
        deaths: Int,
        score: Int,
        difficulty: String,
        personalMaxDifficulty: String
    ): Result<Unit> {
        val firestore = db ?: return Result.success(Unit)
        var path = "users"
        return try {
            val uid = requireUserId()
            val userRef = firestore.collection("users").document(uid)
            path = userRef.path
            val snap = userRef.get().await()
            if (!snap.exists()) {
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "callsign" to callsign.take(24).padEnd(3, '_'),
                        "personalMaxDifficulty" to personalMaxDifficulty,
                        "selectedAircraft" to aircraft,
                        "totalKills" to kills.toLong(),
                        "totalScore" to score.toLong(),
                        "matchesPlayed" to 1L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                userRef.update(
                    mapOf(
                        "personalMaxDifficulty" to personalMaxDifficulty,
                        "selectedAircraft" to aircraft,
                        "totalKills" to FieldValue.increment(kills.toLong()),
                        "totalScore" to FieldValue.increment(score.toLong()),
                        "matchesPlayed" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val matchRef = userRef.collection("matches").document()
            path = matchRef.path
            matchRef.set(
                mapOf(
                    "userId" to uid,
                    "arena" to arena,
                    "mode" to mode,
                    "aircraft" to aircraft,
                    "team" to team,
                    "kills" to kills.toLong(),
                    "deaths" to deaths.toLong(),
                    "score" to score.toLong(),
                    "difficulty" to difficulty,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val lbRef = firestore.collection("leaderboard").document(uid)
            path = lbRef.path
            val existingLb = lbRef.get().await()
            val prevHigh = existingLb.getLong("highScore") ?: 0L
            val prevKills = existingLb.getLong("bestKills") ?: 0L
            lbRef.set(
                mapOf(
                    "userId" to uid,
                    "callsign" to callsign.take(24).padEnd(3, '_'),
                    "highScore" to maxOf(prevHigh, score.toLong()),
                    "bestKills" to maxOf(prevKills, kills.toLong()),
                    "unlockedDifficulty" to personalMaxDifficulty,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}

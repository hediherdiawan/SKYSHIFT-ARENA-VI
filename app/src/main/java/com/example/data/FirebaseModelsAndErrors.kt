package com.example.data

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

object FirebaseEnvironmentConfig {
    fun isFirebaseConfigured(context: Context): Boolean {
        val apps = FirebaseApp.getApps(context.applicationContext)
        return apps.isNotEmpty() && resolveWebClientId(context) != null && resolveFirestoreDatabaseId(context) != null
    }

    fun resolveWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId == 0) return null
        val v = context.getString(resId)
        return v.takeIf { it.isNotBlank() }
    }

    fun resolveFirestoreDatabaseId(context: Context): String? {
        val resId = context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
        if (resId == 0) return null
        val v = context.getString(resId)
        return v.takeIf { it.isNotBlank() }
    }
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Throwable) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val callsign: String = "Pilot",
    val personalMaxDifficulty: String = "NORMAL",
    val selectedAircraft: String = "STARSHIP_ENTERPRISE",
    val totalKills: Long = 0L,
    val totalScore: Long = 0L,
    val matchesPlayed: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudMatchRoom(
    @DocumentId val id: String = "",
    val hostUserId: String = "",
    val roomName: String = "Skyshift Arena",
    val arena: String = "MOUNTAIN_WARFARE",
    val mode: String = "TEAM_DEATHMATCH",
    val effectiveDifficulty: String = "NORMAL",
    val status: String = "ACTIVE",
    val autoBalance: Boolean = true,
    val friendlyFire: Boolean = false,
    val minBots: Long = 2L,
    val maxBots: Long = 12L,
    val botsPerPlayer: Long = 4L,
    val dynamicBotReduction: Boolean = true,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudLeaderboardEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val callsign: String = "Pilot",
    val highScore: Long = 0L,
    val bestKills: Long = 0L,
    val unlockedDifficulty: String = "NORMAL",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

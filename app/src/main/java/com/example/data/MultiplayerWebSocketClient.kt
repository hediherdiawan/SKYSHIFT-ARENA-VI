package com.example.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class ConnectionStatus {
    LOCAL_AUTHORITATIVE,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}

class MultiplayerWebSocketClient {
    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .connectTimeout(6, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var lastUrl: String? = null
    private var lastJoinPayload: JSONObject? = null
    private var attemptCount = 0

    private val _status = MutableStateFlow(ConnectionStatus.LOCAL_AUTHORITATIVE)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _lastSnapshotJson = MutableStateFlow<JSONObject?>(null)
    val lastSnapshotJson: StateFlow<JSONObject?> = _lastSnapshotJson.asStateFlow()

    fun connect(
        wsUrl: String,
        roomId: String,
        playerId: String,
        callsign: String,
        aircraftId: String,
        personalDifficulty: String,
        requestedTeam: String
    ) {
        if (wsUrl.isBlank()) {
            _status.value = ConnectionStatus.LOCAL_AUTHORITATIVE
            return
        }
        lastUrl = wsUrl
        lastJoinPayload = JSONObject().apply {
            put("type", "JOIN")
            put("roomId", roomId)
            put("playerId", playerId)
            put("callsign", callsign)
            put("aircraft", aircraftId)
            put("personalDifficulty", personalDifficulty)
            put("requestedTeam", requestedTeam)
        }
        openSocket(wsUrl)
    }

    private fun openSocket(wsUrl: String) {
        reconnectJob?.cancel()
        webSocket?.close(1000, "Replacing socket")
        _status.value = if (attemptCount == 0) ConnectionStatus.CONNECTING else ConnectionStatus.RECONNECTING

        val req = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                attemptCount = 0
                _status.value = ConnectionStatus.CONNECTED
                lastJoinPayload?.let { webSocket.send(it.toString()) }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val json = JSONObject(text)
                    _lastSnapshotJson.value = json
                } catch (e: Exception) {
                    Log.w("WSClient", "Invalid WS payload: ${e.message}")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w("WSClient", "WebSocket failure: ${t.message}")
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (code != 1000 && lastUrl != null) {
                    scheduleReconnect()
                }
            }
        })
    }

    private fun scheduleReconnect() {
        val url = lastUrl ?: return
        if (reconnectJob?.isActive == true) return
        attemptCount++
        if (attemptCount > 5) {
            _status.value = ConnectionStatus.LOCAL_AUTHORITATIVE
            return
        }
        _status.value = ConnectionStatus.RECONNECTING
        val delayMs = minOf(8000L, 1000L * attemptCount)
        reconnectJob = scope.launch {
            delay(delayMs)
            openSocket(url)
        }
    }

    fun sendInput(x: Float, y: Float, angleDeg: Float) {
        val ws = webSocket ?: return
        val payload = JSONObject().apply {
            put("type", "INPUT")
            put("x", x)
            put("y", y)
            put("angleDeg", angleDeg)
        }
        ws.send(payload.toString())
    }

    fun sendFireMissile() {
        val ws = webSocket ?: return
        ws.send(JSONObject().apply { put("type", "FIRE_MISSILE") }.toString())
    }

    fun disconnect() {
        lastUrl = null
        reconnectJob?.cancel()
        webSocket?.close(1000, "Client disconnected")
        webSocket = null
        _status.value = ConnectionStatus.LOCAL_AUTHORITATIVE
    }
}

package com.example.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicInteger

enum class RealtimeStatus(val label: String) {
    DISCONNECTED("Desconectado"),
    CONNECTING("Conectando Realtime..."),
    CONNECTED("Realtime ativo"),
    RECONNECTING("Reconectando Realtime...")
}

/**
 * Cliente WebSocket leve para Supabase Realtime (Phoenix Channels) com heartbeat e reconexão automática.
 */
class SupabaseRealtimeClient(
    private val okHttpClient: OkHttpClient,
    private val scope: CoroutineScope
) {
    private val _status = MutableStateFlow(RealtimeStatus.DISCONNECTED)
    val status: StateFlow<RealtimeStatus> = _status.asStateFlow()

    private val _changeEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val changeEvents: SharedFlow<String> = _changeEvents.asSharedFlow()

    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var currentAccessToken: String? = null
    private val refCounter = AtomicInteger(1)

    fun connect(accessToken: String) {
        if (!SupabaseConfig.isConfigured || accessToken.isBlank()) return
        currentAccessToken = accessToken
        reconnectJob?.cancel()
        openSocket(accessToken)
    }

    fun updateAccessToken(newAccessToken: String) {
        if (!SupabaseConfig.isConfigured || newAccessToken.isBlank()) return
        if (currentAccessToken == newAccessToken) return
        currentAccessToken = newAccessToken
        val ws = webSocket
        if (ws != null && _status.value == RealtimeStatus.CONNECTED) {
            val ref = refCounter.getAndIncrement()
            val payload = """{"topic":"realtime:helpdesk_live","event":"access_token","payload":{"access_token":"$newAccessToken"},"ref":"$ref"}"""
            if (!ws.send(payload)) {
                openSocket(newAccessToken)
            }
        } else {
            openSocket(newAccessToken)
        }
    }

    fun disconnect() {
        currentAccessToken = null
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        webSocket?.close(1000, "logout")
        webSocket = null
        _status.value = RealtimeStatus.DISCONNECTED
    }

    private fun openSocket(accessToken: String) {
        _status.value = RealtimeStatus.CONNECTING
        webSocket?.cancel()
        val request = Request.Builder()
            .url(SupabaseConfig.realtimeWebsocketUrl())
            .build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _status.value = RealtimeStatus.CONNECTED
                joinPostgresChannel(webSocket, accessToken)
                startHeartbeat(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("postgres_changes") || text.contains("INSERT") || text.contains("UPDATE")) {
                    _changeEvents.tryEmit(text)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _status.value = RealtimeStatus.RECONNECTING
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (currentAccessToken != null) {
                    _status.value = RealtimeStatus.RECONNECTING
                    scheduleReconnect()
                } else {
                    _status.value = RealtimeStatus.DISCONNECTED
                }
            }
        })
    }

    private fun joinPostgresChannel(ws: WebSocket, accessToken: String) {
        val ref = refCounter.getAndIncrement()
        val payload = """
            {
              "topic": "realtime:helpdesk_live",
              "event": "phx_join",
              "payload": {
                "config": {
                  "broadcast": {"self": false},
                  "postgres_changes": [
                    {"event": "*", "schema": "public", "table": "tickets"},
                    {"event": "INSERT", "schema": "public", "table": "ticket_comments"},
                    {"event": "*", "schema": "public", "table": "chat_rooms"},
                    {"event": "INSERT", "schema": "public", "table": "chat_messages"},
                    {"event": "INSERT", "schema": "public", "table": "notifications"},
                    {"event": "*", "schema": "public", "table": "profiles"},
                    {"event": "INSERT", "schema": "public", "table": "app_releases"}
                  ]
                },
                "access_token": "$accessToken"
              },
              "ref": "$ref"
            }
        """.trimIndent()
        ws.send(payload)
    }

    private fun startHeartbeat(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(25_000)
                val ref = refCounter.getAndIncrement()
                ws.send("""{"topic":"phoenix","event":"heartbeat","payload":{},"ref":"$ref"}""")
            }
        }
    }

    private fun scheduleReconnect() {
        heartbeatJob?.cancel()
        val token = currentAccessToken ?: return
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            delay(5_000)
            if (currentAccessToken != null) {
                openSocket(token)
            }
        }
    }
}

package com.barrersoftware.havenstudio.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

sealed class WsEvent {
    data class StateChanged(val state: WsConnectionState) : WsEvent()
    data class AuthOk(val username: String) : WsEvent()
    data object AuthExpired : WsEvent()
    data class ConversationId(val id: String) : WsEvent()
    data class Token(val text: String) : WsEvent()
    data class Typing(val active: Boolean) : WsEvent()
    data class AgentToolCall(val tool: String, val args: String, val iteration: Int) : WsEvent()
    data class AgentToolResult(val tool: String, val result: String, val iteration: Int) : WsEvent()
    data object Done : WsEvent()
    data class Warning(val message: String) : WsEvent()
    data class ModelsUpdated(val addedCount: Int, val removedCount: Int) : WsEvent()
    data class Error(val message: String) : WsEvent()
}

class HavenWebSocketClient(
    private val scope: CoroutineScope,
    private val onEvent: (WsEvent) -> Unit
) {
    private val wsHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var socket: WebSocket? = null
    @Volatile
    private var activeSession: UserSession? = null
    private val manualClose = AtomicBoolean(false)
    private val authenticated = AtomicBoolean(false)
    private val retryAttempt = AtomicInteger(0)
    private var reconnectJob: Job? = null

    val isReady: Boolean
        get() = socket != null && authenticated.get()

    fun connect(session: UserSession) {
        if (session.serverUrl.isBlank()) return
        disconnect()
        manualClose.set(false)
        activeSession = session
        retryAttempt.set(0)
        openSocket(session, isReconnect = false)
    }

    fun disconnect() {
        manualClose.set(true)
        reconnectJob?.cancel()
        reconnectJob = null
        authenticated.set(false)
        socket?.close(1000, "client_disconnect")
        socket = null
        onEvent(WsEvent.StateChanged(WsConnectionState.DISCONNECTED))
    }

    private fun toWsUrl(httpBase: String): String {
        val clean = httpBase.trim().trimEnd('/')
        val wsBase = when {
            clean.startsWith("https://", true) -> "wss://" + clean.substring(8)
            clean.startsWith("http://", true) -> "ws://" + clean.substring(7)
            else -> "ws://$clean"
        }
        return "$wsBase/ws/android-${UUID.randomUUID().toString().take(8)}"
    }

    private fun openSocket(session: UserSession, isReconnect: Boolean) {
        if (manualClose.get()) return
        authenticated.set(false)
        onEvent(WsEvent.StateChanged(if (isReconnect) WsConnectionState.RECONNECTING else WsConnectionState.CONNECTING))

        val req = Request.Builder()
            .url(toWsUrl(session.serverUrl))
            .build()

        socket = wsHttp.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                retryAttempt.set(0)
                if (session.token.isNotBlank() && session.token != "noauth") {
                    webSocket.send(JSONObject().put("token", session.token).toString())
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val j = JSONObject(text)
                    when (j.optString("type")) {
                        "auth_ok" -> {
                            authenticated.set(true)
                            onEvent(WsEvent.StateChanged(WsConnectionState.CONNECTED))
                            onEvent(WsEvent.AuthOk(j.optString("user", session.username)))
                        }
                        "conversation_id" -> {
                            val id = j.optString("content")
                            if (id.isNotBlank()) onEvent(WsEvent.ConversationId(id))
                        }
                        "token" -> {
                            val tok = j.optString("content", "")
                            if (tok.isNotEmpty()) onEvent(WsEvent.Token(tok))
                        }
                        "typing" -> {
                            onEvent(WsEvent.Typing(j.optBoolean("content", false)))
                        }
                        "agent_tool_call" -> {
                            onEvent(
                                WsEvent.AgentToolCall(
                                    tool = j.optString("tool", "tool"),
                                    args = j.optString("args", ""),
                                    iteration = j.optInt("iteration", 0)
                                )
                            )
                        }
                        "agent_tool_result" -> {
                            onEvent(
                                WsEvent.AgentToolResult(
                                    tool = j.optString("tool", "tool"),
                                    result = j.optString("result", ""),
                                    iteration = j.optInt("iteration", 0)
                                )
                            )
                        }
                        "done" -> onEvent(WsEvent.Done)
                        "warning" -> onEvent(WsEvent.Warning(j.optString("content", "")))
                        "models_updated" -> {
                            val added = j.optJSONArray("added")?.length() ?: 0
                            val removed = j.optJSONArray("removed")?.length() ?: 0
                            onEvent(WsEvent.ModelsUpdated(added, removed))
                        }
                        "error" -> onEvent(WsEvent.Error(j.optString("content", "Server error")))
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                authenticated.set(false)
                webSocket.close(1000, null)
                if (code == 1008 && reason.equals("unauthorized", ignoreCase = true)) {
                    manualClose.set(true)
                    onEvent(WsEvent.StateChanged(WsConnectionState.DISCONNECTED))
                    onEvent(WsEvent.AuthExpired)
                } else {
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                authenticated.set(false)
                socket = null
                if (response?.code == 401) {
                    manualClose.set(true)
                    onEvent(WsEvent.StateChanged(WsConnectionState.DISCONNECTED))
                    onEvent(WsEvent.AuthExpired)
                } else {
                    scheduleReconnect()
                }
            }
        })
    }

    private fun scheduleReconnect() {
        if (manualClose.get()) return
        val session = activeSession ?: return
        onEvent(WsEvent.StateChanged(WsConnectionState.RECONNECTING))
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            val attempt = retryAttempt.incrementAndGet()
            val backoffMs = (1000L * (1 shl (attempt - 1).coerceAtMost(4))).coerceAtMost(15000L)
            delay(backoffMs)
            if (!manualClose.get()) {
                openSocket(session, isReconnect = true)
            }
        }
    }

    fun sendChat(
        content: String,
        model: String,
        conversationId: String?,
        newConversation: Boolean,
        agentMode: Boolean,
        imageBase64: String?,
        effort: String? = null
    ): Boolean {
        val ws = socket ?: return false
        if (!authenticated.get()) return false
        val payload = JSONObject()
            .put("content", content)
            .put("model", model)
            .put("agent_mode", agentMode)
        if (!effort.isNullOrBlank()) {
            payload.put("effort", effort)
        }
        if (newConversation) {
            payload.put("new_conversation", true)
        } else if (!conversationId.isNullOrBlank()) {
            payload.put("conversation_id", conversationId)
        }
        if (!imageBase64.isNullOrBlank()) {
            payload.put("images", JSONArray().put(imageBase64))
        }
        return ws.send(payload.toString())
    }
}

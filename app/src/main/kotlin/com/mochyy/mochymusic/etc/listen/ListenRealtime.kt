// ListenRealtime.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.listen

import com.mochyy.mochymusic.etc.cloud.Supabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hears a Listen Together session's changes the moment they're saved: one Supabase Realtime channel for the session's
 * row, using Realtime's documented channel messages (join, heartbeat every 25 s, access token updates). Row level
 * security on the server decides who hears anything, so only the host and joined guests get changes.
 *
 * A dropped connection comes back by itself after a pause that grows (1, 2, 5, 10, 30 s); [onConnected] runs after
 * every (re)connection so the owner can read the whole state once, catching up on anything missed while away. Nothing
 * here polls: between changes the only traffic is the heartbeat.
 */
class ListenRealtime(
    private val scope: CoroutineScope,
    private val sessionId: String,
    private val token: suspend () -> String,
    private val onChange: (ListenState, ended: Boolean) -> Unit,
    private val onConnected: () -> Unit,
    private val onClosedForGood: () -> Unit = {},
) {
    private val refs = AtomicInteger(1)
    private val topic = "realtime:listen-$sessionId"
    @Volatile private var socket: WebSocket? = null
    @Volatile private var stopped = false
    private var heartbeat: Job? = null
    private var reconnects = 0

    fun start() {
        stopped = false
        scope.launch { connect() }
    }

    fun stop() {
        stopped = true
        heartbeat?.cancel()
        socket?.close(1000, null)
        socket = null
    }

    /** a renewed sign-in token, so the channel keeps its rights when the old one runs out */
    fun refreshToken(newToken: String) {
        send(JSONObject().put("topic", topic).put("event", "access_token").put("payload", JSONObject().put("access_token", newToken)))
    }

    private suspend fun connect() {
        if (stopped) return
        val access = runCatching { token() }.getOrElse {
            Timber.tag(Tag).w(it, "no token for realtime")
            onClosedForGood()
            return
        }
        val url = Supabase.url.replace("https://", "wss://") + "/realtime/v1/websocket?apikey=${Supabase.publishableKey}&vsn=1.0.0"
        socket = Supabase.client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val change = JSONObject().put("event", "UPDATE").put("schema", "public").put("table", "etc_listen_sessions").put("filter", "id=eq.$sessionId")
                val join = JSONObject().put("topic", topic).put("event", "phx_join").put("ref", refs.getAndIncrement().toString())
                    .put("payload", JSONObject().put("config", JSONObject().put("postgres_changes", JSONArray().put(change))).put("access_token", access))
                webSocket.send(join.toString())
                startHeartbeat()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (message.optString("event")) {
                    "phx_reply" -> if (message.optJSONObject("payload")?.optString("status") == "ok" && message.optString("topic") == topic) {
                        reconnects = 0
                        onConnected()
                    }
                    "postgres_changes" -> message.optJSONObject("payload")?.optJSONObject("data")?.optJSONObject("record")?.let { record ->
                        onChange(ListenRepository.stateOf(record), record.optString("status") == "ended")
                    }
                    "phx_error", "phx_close" -> if (message.optString("topic") == topic) webSocket.close(1000, null)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = again()
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Timber.tag(Tag).d(t, "realtime dropped")
                response?.close()
                again()
            }
        })
    }

    private fun startHeartbeat() {
        heartbeat?.cancel()
        heartbeat = scope.launch {
            while (isActive && !stopped) {
                delay(HeartbeatMs)
                send(JSONObject().put("topic", "phoenix").put("event", "heartbeat").put("payload", JSONObject()).put("ref", refs.getAndIncrement().toString()))
            }
        }
    }

    private fun again() {
        heartbeat?.cancel()
        socket = null
        if (stopped) return
        val wait = Backoff[reconnects.coerceAtMost(Backoff.lastIndex)]
        reconnects++
        scope.launch {
            delay(wait)
            connect()
        }
    }

    private fun send(message: JSONObject) {
        socket?.send(message.toString())
    }

    private companion object {
        const val Tag = "ListenRealtime"
        const val HeartbeatMs = 25_000L
        val Backoff = longArrayOf(1_000, 2_000, 5_000, 10_000, 30_000)
    }
}

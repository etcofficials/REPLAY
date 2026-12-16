// Listen.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.
// Listen Together on Windows: the same REPLAY Cloud functions and realtime channel as REPLAY on Android
// (app/.../etc/listen), so a PC and a phone can listen together in either role.

package com.etclabs.replay.desktop.data

import com.etclabs.replay.desktop.media.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

class ListenException(val code: String, message: String) : Exception(message)

data class ListenTrack(val id: String, val title: String, val artist: String, val album: String?, val artwork: String?, val durationMs: Long)
data class ListenState(val track: ListenTrack?, val positionMs: Long, val playing: Boolean, val stateAtMs: Long, val version: Long)
data class ListenPerson(val userId: String?, val username: String, val role: String, val status: String)
data class ListenSession(
    val id: String, val status: String, val isHost: Boolean, val invitationsOpen: Boolean, val requireApproval: Boolean,
    val guestsCanControl: Boolean, val host: ListenPerson?, val members: List<ListenPerson>, val state: ListenState,
    val clockOffsetMs: Long, val myStatus: String?,
)
data class ListenInvite(val code: String, val expiresAtMs: Long)
data class ListenPreview(val valid: Boolean, val reason: String?, val hostName: String?, val trackTitle: String?, val trackArtist: String?, val requireApproval: Boolean, val listeners: Int)

/** the pure parts, the same rules as Android's ListenSync */
object ListenSync {
    const val DriftToleranceMs = 2_000L
    private const val CodeAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun expectedPosition(state: ListenState, localNowMs: Long, clockOffsetMs: Long): Long {
        val base = state.positionMs.coerceAtLeast(0)
        if (!state.playing) return base
        val moved = (localNowMs + clockOffsetMs - state.stateAtMs).coerceAtLeast(0)
        val length = state.track?.durationMs ?: 0
        return if (length > 0) (base + moved).coerceAtMost(length) else base + moved
    }

    /** letters and digits only, upper case, exactly ten; also takes a whole invitation link */
    fun normalizeCode(raw: String): String? {
        val fromLink = Regex("[?&]c=([A-Za-z0-9-]+)").find(raw)?.groupValues?.get(1) ?: Regex("replay://listen/([A-Za-z0-9-]+)").find(raw)?.groupValues?.get(1)
        return (fromLink ?: raw).filter { it.isLetterOrDigit() }.uppercase().takeIf { it.length == 10 && it.all { c -> c in CodeAlphabet } }
    }

    fun displayCode(code: String): String = if (code.length == 10) code.substring(0, 5) + "-" + code.substring(5) else code
    fun inviteUrl(code: String) = "https://etcofficials.github.io/ETC-LABS/listen/?c=$code"

    fun parseTime(text: String?): Long = runCatching { Instant.parse(text!!.replace(' ', 'T').let { if (it.endsWith("+00")) "$it:00" else it }).toEpochMilli() }
        .recoverCatching { java.time.OffsetDateTime.parse(text!!).toInstant().toEpochMilli() }.getOrDefault(0L)
}

/** the REPLAY Cloud functions; every one checks who is asking on the server */
object ListenApi {
    private suspend fun token(): String = Account.token() ?: throw ListenException("not_signed_in", "Sign in to your ETC Account to listen together")

    private suspend fun rpc(name: String, body: JSONObject): String {
        val r = Cloud.call("POST", "/rest/v1/rpc/$name", token(), body.toString())
        if (!r.ok) {
            val message = runCatching { JSONObject(r.body).optString("message") }.getOrNull().orEmpty()
            throw ListenException(message.ifBlank { "http_${r.code}" }, message.ifBlank { "REPLAY Cloud answered ${r.code}" })
        }
        return r.body
    }

    suspend fun start(): Pair<ListenSession, ListenInvite> {
        val sent = System.currentTimeMillis()
        val j = JSONObject(rpc("etc_listen_start", JSONObject().put("p_require_approval", false).put("p_guests_can_control", false)))
        return sessionOf(j, sent) to inviteOf(j.getJSONObject("invite"))
    }
    suspend fun newInvite(session: String) = inviteOf(JSONObject(rpc("etc_listen_new_invite", JSONObject().put("p_session", session))))
    suspend fun end(session: String) { rpc("etc_listen_end", JSONObject().put("p_session", session)) }
    suspend fun leave(session: String) { rpc("etc_listen_leave", JSONObject().put("p_session", session)) }
    suspend fun update(session: String, track: ListenTrack?, positionMs: Long, playing: Boolean): ListenSession {
        val sent = System.currentTimeMillis()
        val t = track?.let { JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("album", it.album ?: JSONObject.NULL).put("artwork", it.artwork ?: JSONObject.NULL).put("duration_ms", it.durationMs) }
        return sessionOf(JSONObject(rpc("etc_listen_update", JSONObject().put("p_session", session).put("p_track", t ?: JSONObject.NULL).put("p_position_ms", positionMs).put("p_playing", playing))), sent)
    }
    suspend fun state(session: String): ListenSession? {
        val sent = System.currentTimeMillis()
        val j = JSONObject(rpc("etc_listen_state", JSONObject().put("p_session", session)))
        return if (j.optString("status") == "gone") null else sessionOf(j, sent)
    }
    suspend fun preview(code: String): ListenPreview {
        val j = JSONObject(rpc("etc_listen_preview", JSONObject().put("p_code", code)))
        if (!j.optBoolean("valid")) return ListenPreview(false, j.optString("reason").ifBlank { "invalid" }, null, null, null, false, 0)
        val track = j.optJSONObject("track")
        return ListenPreview(true, null, j.optJSONObject("host")?.optString("username"), track?.optString("title"), track?.optString("artist"), j.optBoolean("require_approval"), j.optInt("listeners"))
    }
    suspend fun join(code: String): Pair<String, String> {
        val j = JSONObject(rpc("etc_listen_join", JSONObject().put("p_code", code)))
        return j.getString("session_id") to j.getString("status")
    }

    private fun inviteOf(j: JSONObject) = ListenInvite(j.getString("code"), ListenSync.parseTime(j.optString("expires_at")))

    fun stateOf(j: JSONObject) = ListenState(
        track = j.optJSONObject("track")?.let {
            ListenTrack(it.optString("id"), it.optString("title"), it.optString("artist"), it.optString("album").takeIf { a -> a.isNotBlank() && a != "null" },
                it.optString("artwork").takeIf { a -> a.isNotBlank() && a != "null" }, it.optLong("duration_ms"))
        }?.takeIf { it.id.isNotBlank() },
        positionMs = j.optLong("position_ms"), playing = j.optBoolean("playing"), stateAtMs = ListenSync.parseTime(j.optString("state_at")), version = j.optLong("state_version"),
    )

    private fun sessionOf(j: JSONObject, sentAt: Long): ListenSession {
        val serverNow = ListenSync.parseTime(j.optString("server_now"))
        val mid = sentAt + (System.currentTimeMillis() - sentAt) / 2
        val members = j.optJSONArray("members")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            .map { ListenPerson(it.optString("user_id").takeIf { s -> s.isNotBlank() }, it.optString("username"), it.optString("role"), it.optString("status")) }
        return ListenSession(
            id = j.optString("session_id"), status = j.optString("status"), isHost = j.optBoolean("is_host"),
            invitationsOpen = j.optBoolean("invitations_open"), requireApproval = j.optBoolean("require_approval"), guestsCanControl = j.optBoolean("guests_can_control"),
            host = j.optJSONObject("host")?.let { ListenPerson(null, it.optString("username"), "host", "joined") }, members = members,
            state = stateOf(j), clockOffsetMs = if (serverNow > 0) serverNow - mid else 0, myStatus = j.optString("my_status").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}

/** the session's row changes as they're saved (Supabase Realtime, heartbeat every 25 s, reconnecting 1/2/5/10/30 s) */
private class ListenChannel(
    private val scope: CoroutineScope,
    private val sessionId: String,
    private val onChange: (ListenState, Boolean) -> Unit,
    private val onConnected: () -> Unit,
) {
    private val refs = AtomicInteger(1)
    private val topic = "realtime:listen-$sessionId"
    @Volatile private var socket: WebSocket? = null
    @Volatile private var stopped = false
    private var heartbeat: Job? = null
    private var reconnects = 0

    fun start() { stopped = false; scope.launch { connect() } }
    fun stop() { stopped = true; heartbeat?.cancel(); socket?.close(1000, null); socket = null }

    private suspend fun connect() {
        if (stopped) return
        val access = Account.token() ?: return
        val key = runCatching { com.etclabs.replay.desktop.BuildConfig.SUPABASE_KEY }.getOrDefault("")
        val url = Cloud.url.replace("https://", "wss://") + "/realtime/v1/websocket?apikey=$key&vsn=1.0.0"
        socket = Cloud.http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val change = JSONObject().put("event", "UPDATE").put("schema", "public").put("table", "etc_listen_sessions").put("filter", "id=eq.$sessionId")
                webSocket.send(JSONObject().put("topic", topic).put("event", "phx_join").put("ref", refs.getAndIncrement().toString())
                    .put("payload", JSONObject().put("config", JSONObject().put("postgres_changes", JSONArray().put(change))).put("access_token", access)).toString())
                heartbeat?.cancel()
                heartbeat = scope.launch {
                    while (isActive && !stopped) {
                        delay(25_000)
                        socket?.send(JSONObject().put("topic", "phoenix").put("event", "heartbeat").put("payload", JSONObject()).put("ref", refs.getAndIncrement().toString()).toString())
                    }
                }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (m.optString("event")) {
                    "phx_reply" -> if (m.optJSONObject("payload")?.optString("status") == "ok" && m.optString("topic") == topic) { reconnects = 0; onConnected() }
                    "postgres_changes" -> m.optJSONObject("payload")?.optJSONObject("data")?.optJSONObject("record")?.let { onChange(ListenApi.stateOf(it), it.optString("status") == "ended") }
                    "phx_error", "phx_close" -> if (m.optString("topic") == topic) webSocket.close(1000, null)
                }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = again()
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { response?.close(); again() }
        })
    }

    private fun again() {
        heartbeat?.cancel(); socket = null
        if (stopped) return
        val wait = longArrayOf(1_000, 2_000, 5_000, 10_000, 30_000)[reconnects.coerceAtMost(4)]
        reconnects++
        scope.launch { delay(wait); connect() }
    }
}

/**
 * Listen Together for this PC. Host: the song playing, play/pause and seeks are saved to the session a moment after they
 * change (several quick changes become one). Guest: the session's song is found by its id and played here at the session's
 * position, with play, pause, seeks and song changes followed as they come in; a drift under 2 s is left alone. Nothing
 * polls: changes arrive over the realtime channel, and the whole state is read once after each (re)connection.
 */
object ListenTogether {
    sealed interface Mode {
        data object Off : Mode
        data class Hosting(val session: ListenSession, val invite: ListenInvite?) : Mode
        data class Waiting(val sessionId: String) : Mode
        data class Following(val session: ListenSession) : Mode
        data class Ended(val reason: String) : Mode
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _mode = MutableStateFlow<Mode>(Mode.Off)
    val mode: StateFlow<Mode> = _mode.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var channel: ListenChannel? = null
    private var hostWatch: Job? = null
    private var waitJob: Job? = null
    private var applied: ListenState? = null
    private var clockOffsetMs = 0L
    @Volatile private var applyingUntil = 0L

    fun clearError() { _error.value = null }

    private fun ListenException.friendly(): String = when (code) {
        "not_signed_in" -> "Sign in to your ETC Account to listen together."
        "invalid", "expired", "invite_expired" -> "That invitation has expired or isn't valid. Ask for a new one."
        "session_ended", "ended" -> "That session has ended."
        "full" -> "That session is full."
        else -> message ?: "Something went wrong. Try again."
    }

    private fun trackOf(song: Song?) = song?.let { ListenTrack(it.id, it.title, it.artist, it.albumName, it.thumbnail, it.duration * 1000L) }
    private fun currentSong(): Song? = Player.queue.value.getOrNull(Player.index.value)

    // ---- host

    suspend fun host() = lock.withLock {
        stopLocal()
        runCatching { ListenApi.start() }.onSuccess { (session, invite) ->
            clockOffsetMs = session.clockOffsetMs
            _mode.value = Mode.Hosting(session, invite)
            sendHost()
            watchHost(session.id)
        }.onFailure { _error.value = (it as? ListenException)?.friendly() ?: "Couldn't reach REPLAY Cloud. Check your connection." }
        Unit
    }

    private fun watchHost(sessionId: String) {
        hostWatch?.cancel()
        // a change saved half a second after it settles: a seek drag or quick skips become one update
        hostWatch = scope.launch {
            combine(Player.index, Player.playing, Player.queue) { i, p, _ -> i to p }.debounce(500).collect { sendHost() }
        }
        scope.launch {
            // seeks: a jump in position the clock can't explain is sent too (checked every 2 s, nothing sent otherwise)
            var lastPos = Player.positionMs.value
            var lastAt = System.currentTimeMillis()
            while (isActive && (_mode.value as? Mode.Hosting)?.session?.id == sessionId) {
                delay(2_000)
                val now = System.currentTimeMillis()
                val pos = Player.positionMs.value
                val expected = lastPos + if (Player.playing.value) now - lastAt else 0
                if (abs(pos - expected) > ListenSync.DriftToleranceMs) sendHost()
                lastPos = pos; lastAt = now
            }
        }
    }

    private suspend fun sendHost() {
        val hosting = _mode.value as? Mode.Hosting ?: return
        runCatching { ListenApi.update(hosting.session.id, trackOf(currentSong()), Player.positionMs.value, Player.playing.value) }
            .onSuccess { s -> clockOffsetMs = s.clockOffsetMs; (_mode.value as? Mode.Hosting)?.let { _mode.value = it.copy(session = s) } }
            .onFailure { if ((it as? ListenException)?.code == "session_ended") { stopLocal(); _mode.value = Mode.Ended("ended") } }
    }

    suspend fun newInvite() {
        val hosting = _mode.value as? Mode.Hosting ?: return
        runCatching { ListenApi.newInvite(hosting.session.id) }.onSuccess { _mode.value = hosting.copy(invite = it) }.onFailure { _error.value = (it as? ListenException)?.friendly() }
    }

    // ---- guest

    suspend fun preview(raw: String): Result<ListenPreview> {
        val code = ListenSync.normalizeCode(raw) ?: return Result.failure(ListenException("invalid", "That doesn't look like an invitation code (10 letters and numbers)."))
        return runCatching { ListenApi.preview(code) }
    }

    suspend fun join(raw: String) = lock.withLock {
        val code = ListenSync.normalizeCode(raw) ?: run { _error.value = "That doesn't look like an invitation code."; return@withLock }
        stopLocal()
        runCatching { ListenApi.join(code) }.onSuccess { (sessionId, status) ->
            if (status == "pending") {
                _mode.value = Mode.Waiting(sessionId)
                waitJob = scope.launch {
                    // waiting for the host to let this PC in: asked every 4 s for up to 3 minutes, then given up
                    repeat(45) {
                        delay(4_000)
                        val s = runCatching { ListenApi.state(sessionId) }.getOrNull()
                        if (s == null) { _mode.value = Mode.Ended("declined"); return@launch }
                        if (s.myStatus == "joined") { follow(s); return@launch }
                    }
                    _mode.value = Mode.Ended("no_answer")
                }
            } else {
                ListenApi.state(sessionId)?.let { follow(it) } ?: run { _mode.value = Mode.Ended("ended") }
            }
        }.onFailure { _error.value = (it as? ListenException)?.friendly() ?: "Couldn't reach REPLAY Cloud. Check your connection." }
        Unit
    }

    private fun follow(session: ListenSession) {
        clockOffsetMs = session.clockOffsetMs
        _mode.value = Mode.Following(session)
        applied = null
        apply(session.state)
        channel = ListenChannel(scope, session.id,
            onChange = { state, ended ->
                if (ended) { stopLocal(); _mode.value = Mode.Ended("ended") }
                else if (applied == null || state.version > applied!!.version) apply(state)
            },
            onConnected = { scope.launch { runCatching { ListenApi.state(session.id) }.getOrNull()?.let { s -> clockOffsetMs = s.clockOffsetMs; apply(s.state) } ?: run { stopLocal(); _mode.value = Mode.Ended("ended") } } },
        ).also { it.start() }
    }

    private fun apply(state: ListenState) {
        val track = state.track ?: return
        applied = state
        applyingUntil = System.currentTimeMillis() + 3_000
        val target = ListenSync.expectedPosition(state, System.currentTimeMillis(), clockOffsetMs)
        val here = currentSong()
        if (here?.id != track.id) {
            val song = Song(track.id, track.title, listOf(null to track.artist), (track.durationMs / 1000).toInt(), track.artwork, null, track.album)
            Player.play(listOf(song), 0)
            scope.launch {
                // the stream takes a moment to open; the position is set once it plays
                var tries = 0
                while (tries < 40 && Player.positionMs.value <= 0 && !Player.playing.value) { delay(250); tries++ }
                Player.seekTo(ListenSync.expectedPosition(state, System.currentTimeMillis(), clockOffsetMs))
                if (!state.playing) Player.pause()
            }
            return
        }
        if (abs(Player.positionMs.value - target) > ListenSync.DriftToleranceMs) Player.seekTo(target)
        if (state.playing && !Player.playing.value) Player.resume()
        if (!state.playing && Player.playing.value) Player.pause()
    }

    // ---- leaving

    suspend fun stop() = lock.withLock {
        when (val m = _mode.value) {
            is Mode.Hosting -> runCatching { ListenApi.end(m.session.id) }
            is Mode.Following -> runCatching { ListenApi.leave(m.session.id) }
            is Mode.Waiting -> runCatching { ListenApi.leave(m.sessionId) }
            else -> Unit
        }
        stopLocal()
        _mode.value = Mode.Off
    }

    private fun stopLocal() {
        hostWatch?.cancel(); hostWatch = null
        waitJob?.cancel(); waitJob = null
        channel?.stop(); channel = null
        applied = null
    }
}

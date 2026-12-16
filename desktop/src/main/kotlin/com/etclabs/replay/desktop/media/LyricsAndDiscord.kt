// LyricsAndDiscord.kt
// REPLAY for Windows (ETC Labs). Synced lyrics from LRCLIB (a free, public lyrics database), and Discord Rich
// Presence over Discord's documented local RPC pipe, with REPLAY's own application ID and no secret or token.

package com.etclabs.replay.desktop.media

import com.etclabs.replay.desktop.BuildConfig
import com.etclabs.replay.desktop.data.Cloud
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

data class LyricLine(val timeMs: Long, val text: String)

object Lyrics {
    private val cache = HashMap<String, List<LyricLine>?>()

    /** synced lines, or null when there are none */
    suspend fun synced(song: Song): List<LyricLine>? = withContext(Dispatchers.IO) {
        cache[song.id]?.let { return@withContext it }
        if (cache.containsKey(song.id)) return@withContext null
        val artist = java.net.URLEncoder.encode(song.artists.firstOrNull()?.second.orEmpty(), "UTF-8")
        val title = java.net.URLEncoder.encode(song.title.substringBefore(" (").substringBefore(" ["), "UTF-8")
        val url = "https://lrclib.net/api/get?artist_name=$artist&track_name=$title" + if (song.duration > 0) "&duration=${song.duration}" else ""
        val lines = runCatching {
            Cloud.http.newCall(Request.Builder().url(url).header("User-Agent", "REPLAY for Windows ${BuildConfig.VERSION} (ETC Labs)").build()).execute().use { r ->
                if (!r.isSuccessful) null else parse(JSONObject(r.body!!.string()).optString("syncedLyrics"))
            }
        }.getOrNull()
        cache[song.id] = lines
        lines
    }

    fun parse(lrc: String?): List<LyricLine>? {
        if (lrc.isNullOrBlank() || lrc == "null") return null
        val re = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")
        return lrc.lineSequence().flatMap { l ->
            val text = l.replace(re, "").trim()
            re.findAll(l).map { m -> LyricLine((m.groupValues[1].toLong() * 60_000 + (m.groupValues[2].toDouble() * 1000).toLong()), text) }
        }.filter { it.text.isNotEmpty() }.sortedBy { it.timeMs }.toList().takeIf { it.isNotEmpty() }
    }
}

/**
 * Discord Rich Presence through the Discord desktop app's local IPC pipe (\\.\pipe\discord-ipc-N), the documented
 * desktop RPC method: a handshake with REPLAY's application ID, then SET_ACTIVITY. No token, no secret, no
 * self-bot. Shows "Listening to REPLAY" with the song, artist, artwork and progress; clears on pause or stop.
 */
object DiscordPresence {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pipe: RandomAccessFile? = null
    private val _state = MutableStateFlow("Off")
    val state: StateFlow<String> = _state.asStateFlow()
    private var lastSent = ""
    private var retryJob: kotlinx.coroutines.Job? = null

    val enabled: Boolean get() = Settings.getBool("discord", true) && BuildConfig.DISCORD_APP_ID.isNotBlank()

    fun setEnabled(on: Boolean) {
        Settings.put("discord", on)
        if (on) update() else clear()
    }

    private fun connect(): Boolean {
        if (pipe != null) return true
        for (i in 0..9) {
            val p = runCatching { RandomAccessFile("\\\\.\\pipe\\discord-ipc-$i", "rw") }.getOrNull() ?: continue
            pipe = p
            if (send(0, JSONObject().put("v", 1).put("client_id", BuildConfig.DISCORD_APP_ID)) && read() != null) {
                _state.value = "Connected"
                return true
            }
            runCatching { p.close() }
            pipe = null
        }
        _state.value = if (enabled) "Discord isn't running" else "Off"
        return false
    }

    private fun send(op: Int, payload: JSONObject): Boolean = runCatching {
        val data = payload.toString().toByteArray()
        val head = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(op).putInt(data.size).array()
        pipe!!.write(head + data)
        true
    }.getOrElse { drop(); false }

    private fun read(): JSONObject? = runCatching {
        val head = ByteArray(8)
        pipe!!.readFully(head)
        val len = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).apply { int }.int
        val body = ByteArray(len)
        pipe!!.readFully(body)
        JSONObject(String(body))
    }.getOrElse { drop(); null }

    private fun drop() {
        runCatching { pipe?.close() }
        pipe = null
        _state.value = "Disconnected"
    }

    /** REPLAY's logo, as published on ETC LAB, for the small picture */
    private const val ReplayLogoUrl = "https://etcofficials.github.io/ETC-LABS/assets/logos/replay.png"

    fun update() {
        if (!enabled) return
        scope.launch {
            val song = Player.current
            val activity = if (song != null && Player.playing.value) {
                val now = System.currentTimeMillis()
                val start = now - Player.positionMs.value
                JSONObject()
                    .put("type", 2)
                    .put("details", song.title.take(128))
                    .put("state", song.artist.take(128).ifBlank { "REPLAY" })
                    .put("timestamps", JSONObject().put("start", start).apply { if (song.duration > 0) put("end", start + song.duration * 1000L) })
                    // the cover large, REPLAY's logo small (both https addresses Discord fetches itself)
                    .put(
                        "assets",
                        JSONObject()
                            .put("large_image", song.thumbnail ?: ReplayLogoUrl)
                            .put("large_text", song.albumName ?: "REPLAY by ETC Labs")
                            .put("small_image", ReplayLogoUrl)
                            .put("small_text", "REPLAY"),
                    )
                    .put("buttons", org.json.JSONArray().put(JSONObject().put("label", "Listen on YouTube Music").put("url", "https://music.youtube.com/watch?v=${song.id}")))
            } else null
            val key = activity?.toString()?.replace(Regex("\"start\":\\d+"), "") ?: "none"
            if (key == lastSent && pipe != null) return@launch
            if (!connect()) { scheduleRetry(); return@launch }
            val ok = send(1, JSONObject().put("cmd", "SET_ACTIVITY").put("nonce", UUID.randomUUID().toString())
                .put("args", JSONObject().put("pid", ProcessHandle.current().pid()).put("activity", activity ?: JSONObject.NULL)))
            if (ok && read() != null) lastSent = key else scheduleRetry()
        }
    }

    /** Discord closed or not started yet: try again every 20 s while something plays */
    private fun scheduleRetry() {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            while (enabled && pipe == null) {
                delay(20_000)
                if (Player.current != null) { lastSent = ""; update() }
            }
        }
    }

    fun clear() {
        scope.launch {
            if (pipe != null) send(1, JSONObject().put("cmd", "SET_ACTIVITY").put("nonce", UUID.randomUUID().toString()).put("args", JSONObject().put("pid", ProcessHandle.current().pid()).put("activity", JSONObject.NULL)))
            lastSent = "none"
        }
    }
}

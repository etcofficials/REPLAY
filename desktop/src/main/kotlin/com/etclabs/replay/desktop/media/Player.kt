// Player.kt
// REPLAY for Windows (ETC Labs). Search and playback: yt-dlp finds songs and their audio stream, ffmpeg decodes it to
// PCM, and Java's own audio output plays it. Nothing is downloaded to keep; the stream plays as it arrives.

package com.etclabs.replay.desktop.media

import com.etclabs.replay.desktop.data.AppDirs
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.log10
import kotlin.math.pow

/** the two helper programs REPLAY for Windows ships with, found next to the app, in %APPDATA%\REPLAY\bin, or on PATH */
object Tools {
    private fun find(name: String): String? {
        val dirs = listOfNotNull(
            System.getProperty("compose.application.resources.dir")?.let { File(it, "bin") },
            AppDirs.file("bin"),
            File("appResources/windows/bin"),
        )
        dirs.map { File(it, name) }.firstOrNull { it.isFile }?.let { return it.absolutePath }
        return System.getenv("PATH")?.split(File.pathSeparator)?.map { File(it, name) }?.firstOrNull { it.isFile }?.absolutePath
    }
    val ytDlp: String? by lazy { find("yt-dlp.exe") }
    val ffmpeg: String? by lazy { find("ffmpeg.exe") }
    val ready: Boolean get() = ytDlp != null && ffmpeg != null

    fun run(vararg args: String, timeoutSec: Long = 30): String? = runCatching {
        val p = ProcessBuilder(*args).redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); return null }
        out
    }.getOrNull()
}

object Search {
    /** songs from YouTube Music's song search, falling back to plain YouTube search */
    suspend fun songs(query: String): List<Song> = withContext(Dispatchers.IO) {
        val yt = Tools.ytDlp ?: return@withContext emptyList()
        val q = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        val raw = Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "--playlist-end", "25", "https://music.youtube.com/search?q=$q#songs", timeoutSec = 40)
            ?: Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "ytsearch20:$query", timeoutSec = 40)
            ?: return@withContext emptyList()
        entries(raw)
    }

    /** the song's own radio: what plays when the queue runs out (the same idea as REPLAY on Android) */
    suspend fun radio(song: Song): List<Song> = withContext(Dispatchers.IO) {
        val yt = Tools.ytDlp ?: return@withContext emptyList()
        val raw = Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "--playlist-end", "25", "https://music.youtube.com/watch?v=${song.id}&list=RDAMVM${song.id}", timeoutSec = 40)
            ?: return@withContext emptyList()
        entries(raw).filter { it.id != song.id }
    }

    private fun entries(raw: String): List<Song> = runCatching {
        val a = JSONObject(raw).optJSONArray("entries") ?: return emptyList()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { e ->
            val id = e.optString("id").takeIf { it.length == 11 } ?: return@mapNotNull null
            val artist = e.optString("artists").takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { org.json.JSONArray(it).optString(0) }.getOrNull() }
                ?: e.optJSONArray("artists")?.optString(0)
                ?: e.optString("channel").ifBlank { e.optString("uploader") }.removeSuffix(" - Topic")
            val thumbs = e.optJSONArray("thumbnails")
            val thumb = thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url") ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
            Song(id, e.optString("title"), listOf(null to artist), e.optDouble("duration", 0.0).toInt(), thumb)
        }
    }.getOrDefault(emptyList())
}

enum class RepeatMode { OFF, ALL, ONE }

object Player {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamCache = ConcurrentHashMap<String, Pair<String, Long>>()

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()
    private val _index = MutableStateFlow(-1)
    val index: StateFlow<Int> = _index.asStateFlow()
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    private val _buffering = MutableStateFlow(false)
    val buffering: StateFlow<Boolean> = _buffering.asStateFlow()
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()
    private val _repeat = MutableStateFlow(RepeatMode.OFF)
    val repeat: StateFlow<RepeatMode> = _repeat.asStateFlow()
    private val _volume = MutableStateFlow(Settings.getFloat("volume", 0.8f))
    val volume: StateFlow<Float> = _volume.asStateFlow()

    val current: Song? get() = _queue.value.getOrNull(_index.value)

    private var job: Job? = null
    private var process: Process? = null
    private var line: SourceDataLine? = null
    @Volatile private var paused = false
    private var listenedMs = 0L

    fun play(songs: List<Song>, start: Int = 0) {
        if (songs.isEmpty()) return
        _queue.value = songs
        startAt(start.coerceIn(0, songs.lastIndex), 0L)
    }

    fun playNext(song: Song) {
        val q = _queue.value.toMutableList()
        q.add((_index.value + 1).coerceAtMost(q.size), song)
        _queue.value = q
        if (_index.value < 0) startAt(0, 0L)
    }

    fun addToQueue(song: Song) {
        _queue.value = _queue.value + song
        if (_index.value < 0) startAt(0, 0L)
    }

    fun removeFromQueue(i: Int) {
        if (i == _index.value) return
        val q = _queue.value.toMutableList().apply { removeAt(i) }
        if (i < _index.value) _index.value -= 1
        _queue.value = q
    }

    fun moveInQueue(from: Int, to: Int) {
        val q = _queue.value.toMutableList()
        if (from !in q.indices || to !in q.indices) return
        val s = q.removeAt(from)
        q.add(to, s)
        val cur = _index.value
        _index.value = when {
            from == cur -> to
            from < cur && to >= cur -> cur - 1
            from > cur && to <= cur -> cur + 1
            else -> cur
        }
        _queue.value = q
    }

    fun toggle() {
        if (current == null) return
        if (_playing.value) pause() else resume()
    }

    fun pause() {
        paused = true
        line?.stop()
        _playing.value = false
        DiscordPresence.update()
    }

    fun resume() {
        if (job?.isActive != true) {
            startAt(_index.value.coerceAtLeast(0), _positionMs.value)
            return
        }
        paused = false
        line?.start()
        _playing.value = true
        DiscordPresence.update()
    }

    fun next() {
        val q = _queue.value
        if (q.isEmpty()) return
        val nextIndex = when {
            _shuffle.value && q.size > 1 -> (q.indices - _index.value).random()
            _index.value + 1 < q.size -> _index.value + 1
            _repeat.value == RepeatMode.ALL -> 0
            else -> { autoplay(); return }
        }
        startAt(nextIndex, 0L)
    }

    fun previous() {
        if (_positionMs.value > 4_000 || _index.value <= 0) seekTo(0) else startAt(_index.value - 1, 0L)
    }

    fun seekTo(ms: Long) {
        if (current == null) return
        startAt(_index.value, ms.coerceAtLeast(0))
    }

    fun setShuffle(on: Boolean) { _shuffle.value = on }
    fun cycleRepeat() { _repeat.value = RepeatMode.entries[(_repeat.value.ordinal + 1) % RepeatMode.entries.size] }

    fun setVolume(v: Float) {
        _volume.value = v.coerceIn(0f, 1f)
        applyVolume()
        Settings.put("volume", _volume.value.toDouble())
    }

    private fun applyVolume() {
        val l = line ?: return
        runCatching {
            val gain = l.getControl(javax.sound.sampled.FloatControl.Type.MASTER_GAIN) as javax.sound.sampled.FloatControl
            val v = _volume.value
            val db = if (v <= 0.001f) gain.minimum else (20f * log10(v.toDouble().pow(1.6)).toFloat()).coerceIn(gain.minimum, gain.maximum)
            gain.value = db
        }
    }

    /** when the queue ends: the last song's radio carries on, skipping songs already queued */
    private fun autoplay() {
        val last = current ?: return
        scope.launch {
            _buffering.value = true
            val more = Search.radio(last).filter { s -> _queue.value.none { it.id == s.id } }.take(15)
            _buffering.value = false
            if (more.isNotEmpty()) {
                _queue.value = _queue.value + more
                startAt(_index.value + 1, 0L)
            } else {
                stopOutput()
                _playing.value = false
                DiscordPresence.update()
            }
        }
    }

    private fun stopOutput() {
        job?.cancel()
        process?.destroyForcibly()
        process = null
        line?.let { runCatching { it.stop(); it.flush(); it.close() } }
        line = null
    }

    private fun startAt(i: Int, fromMs: Long) {
        val previous = current
        if (previous != null && listenedMs > 0 && (i != _index.value || fromMs == 0L)) {
            val ms = listenedMs
            scope.launch { Library.recordPlay(previous, ms) }
            listenedMs = 0
        }
        stopOutput()
        _index.value = i
        val song = current ?: return
        _positionMs.value = fromMs
        _error.value = null
        paused = false
        _playing.value = true
        _buffering.value = true
        DiscordPresence.update()
        job = scope.launch {
            val ff = Tools.ffmpeg
            val url = streamUrl(song.id)
            if (ff == null || url == null) {
                _buffering.value = false
                _playing.value = false
                _error.value = if (!Tools.ready) "REPLAY's playback helpers are missing. Reinstall REPLAY." else "This song can't be played right now."
                return@launch
            }
            val format = AudioFormat(44_100f, 16, 2, true, false)
            val p = ProcessBuilder(
                ff, "-hide_banner", "-loglevel", "quiet", "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5",
                "-ss", "%.3f".format(java.util.Locale.ROOT, fromMs / 1000.0), "-i", url, "-vn", "-f", "s16le", "-ac", "2", "-ar", "44100", "pipe:1",
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process = p
            val out = AudioSystem.getSourceDataLine(format).apply { open(format, 44_100 * 4 / 4) }
            line = out
            applyVolume()
            out.start()
            val input: InputStream = p.inputStream
            val buffer = ByteArray(8192)
            var written = 0L
            var first = true
            while (isActive) {
                if (paused) { delay(50); continue }
                val n = input.read(buffer)
                if (n < 0) break
                if (first) { _buffering.value = false; first = false }
                out.write(buffer, 0, n)
                written += n
                val ms = written * 1000 / (44_100 * 4)
                listenedMs += (fromMs + ms) - _positionMs.value
                _positionMs.value = fromMs + ms
            }
            if (isActive) {
                out.drain()
                // the song ended by itself
                withContext(Dispatchers.Default) {
                    if (_repeat.value == RepeatMode.ONE) startAt(_index.value, 0L) else next()
                }
            }
        }
    }

    /** the audio stream's address, asked of yt-dlp and kept for a few hours (they expire) */
    private suspend fun streamUrl(id: String): String? = withContext(Dispatchers.IO) {
        streamCache[id]?.takeIf { System.currentTimeMillis() - it.second < 3 * 3_600_000L }?.let { return@withContext it.first }
        val yt = Tools.ytDlp ?: return@withContext null
        val url = Tools.run(yt, "-f", "bestaudio[ext=m4a]/bestaudio", "-g", "--no-playlist", "--no-warnings", "https://music.youtube.com/watch?v=$id", timeoutSec = 45)
            ?.lineSequence()?.firstOrNull { it.startsWith("http") }
        url?.also { streamCache[id] = it to System.currentTimeMillis() }
    }

    fun shutdown() {
        current?.let { s -> if (listenedMs > 0) kotlinx.coroutines.runBlocking { runCatching { Library.recordPlay(s, listenedMs) } } }
        stopOutput()
        DiscordPresence.clear()
    }
}

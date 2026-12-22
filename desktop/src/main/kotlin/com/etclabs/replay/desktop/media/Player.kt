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
import kotlinx.coroutines.flow.distinctUntilChanged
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
    suspend fun radio(song: Song, size: Int = 25): List<Song> = withContext(Dispatchers.IO) {
        val yt = Tools.ytDlp ?: return@withContext emptyList()
        val raw = Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "--playlist-end", "$size", "https://music.youtube.com/watch?v=${song.id}&list=RDAMVM${song.id}", timeoutSec = 40)
            ?: return@withContext emptyList()
        entries(raw).filter { it.id != song.id }
    }

    /** a YouTube Music playlist's songs (for mood collections and starter mixes), at most 80 */
    suspend fun playlist(id: String): List<Song> = withContext(Dispatchers.IO) {
        val yt = Tools.ytDlp ?: return@withContext emptyList()
        val raw = Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "--playlist-end", "80", "https://music.youtube.com/playlist?list=$id", timeoutSec = 45)
            ?: return@withContext emptyList()
        entries(raw)
    }

    fun entries(raw: String): List<Song> = runCatching {
        val a = JSONObject(raw).optJSONArray("entries") ?: return emptyList()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { e ->
            val id = e.optString("id").takeIf { it.length == 11 } ?: return@mapNotNull null
            // org.json gives "null" for a missing value: never shown as an artist
            fun s(v: String?) = v?.takeIf { it.isNotBlank() && it != "null" }
            val artist = s(e.optString("artists"))?.let { runCatching { org.json.JSONArray(it).optString(0) }.getOrNull() }?.let(::s)
                ?: s(e.optJSONArray("artists")?.optString(0))
                ?: (s(e.optString("channel")) ?: s(e.optString("uploader")) ?: "").removeSuffix(" - Topic")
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

    /**
     * The position for things that only show it (the seek bar, the time): four steps a second. The player updates the
     * real position about 21 times a second, and on Windows every change repaints the whole window, so a bar that moves
     * by a pixel or less each time cost a repaint 21 times a second for as long as music played.
     */
    val shownPositionMs: kotlinx.coroutines.flow.Flow<Long> = kotlinx.coroutines.flow.merge(
        // every 264 ms, on the same step boundaries as the scenes' animation (66 ms), so the bar moves in their frames
        kotlinx.coroutines.flow.flow { while (true) { delay(com.etclabs.replay.design.SceneTick.untilNext(264)); emit(_positionMs.value) } },
        // a jump (a seek, a new song) shows at once
        jumps(),
    ).distinctUntilChanged()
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

    // REPLAY 2.0 Up Next: which queued songs the listener added and which autoplay added, and what the queue is
    private val _manual = MutableStateFlow<Set<String>>(emptySet())
    val manual: StateFlow<Set<String>> = _manual.asStateFlow()
    private val _auto = MutableStateFlow<Set<String>>(emptySet())
    val auto: StateFlow<Set<String>> = _auto.asStateFlow()
    private val _context = MutableStateFlow<String?>(null)
    /** what's playing from: a playlist's or section's name, or "Songs like <song>" for a song's radio */
    val context: StateFlow<String?> = _context.asStateFlow()
    @Volatile private var radioGeneration = 0
    @Volatile private var unplayableRun = 0

    /** a collection in its own order: a playlist, an album, a mix or a Home section */
    fun play(songs: List<Song>, start: Int = 0, title: String? = null) {
        if (songs.isEmpty()) return
        radioGeneration++
        _queue.value = songs
        _manual.value = emptySet()
        _auto.value = emptySet()
        _context.value = title
        startAt(start.coerceIn(0, songs.lastIndex), 0L)
    }

    /**
     * One song picked on its own (a Home card, a search result, a recently played song): it plays at once, and what
     * follows is its own radio in its language (the same rule as REPLAY for Android), never the next card on screen.
     */
    fun playSongRadio(song: Song) {
        play(listOf(song), 0, "Songs like ${song.title}")
        val generation = radioGeneration
        scope.launch {
            val radio = Search.radio(song, 50).filter { it.id != song.id }
            // a search result often has no artist: the one yt-dlp reports with the stream is used for the language
            var seed = song
            if (seed.artist.isBlank()) {
                repeat(60) { if (artistsOf[song.id] == null) delay(250) }
                artistsOf[song.id]?.let { seed = song.copy(artists = listOf(null to it)) }
            }
            // REPLAY's shared song radio (the same as on Android): the song's language, the person's taste, no repeats
            val kept = runCatching { com.etclabs.replay.desktop.data.MixBook.songRadio(seed, radio) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: sameLanguage(seed, radio)
            if (generation != radioGeneration) return@launch
            val have = _queue.value.map { it.id }.toHashSet()
            val add = kept.filter { it.id !in have }
            _queue.value = _queue.value + add
            // the radio's songs are recommendations: songs added by hand always go ahead of them
            _auto.value = _auto.value + add.map { it.id }
            prefetchNext()
        }
    }

    /** a radio's songs in the seed song's language when both are known; never leaves fewer than five */
    private suspend fun sameLanguage(seed: Song, songs: List<Song>): List<Song> {
        val langs = com.etclabs.replay.desktop.data.MixBook.languages
        val seedArtist = seed.artists.firstOrNull()?.second.orEmpty()
        if (seedArtist.isBlank()) return songs
        val known = langs.resolve(listOf(seed.title to seedArtist) + songs.map { it.title to (it.artists.firstOrNull()?.second.orEmpty()) })
        val seedLang = known[com.etclabs.replay.intel.Languages.keyOf(seedArtist)] ?: return songs
        val kept = songs.filter { s ->
            val a = com.etclabs.replay.intel.Languages.keyOf(s.artists.firstOrNull()?.second.orEmpty())
            a == com.etclabs.replay.intel.Languages.keyOf(seedArtist) || com.etclabs.replay.intel.Languages.fits(known[a], seedLang)
        }
        return if (kept.size >= minOf(5, songs.size)) kept else songs
    }

    /** right after the current song, ahead of everything else */
    fun playNext(song: Song) {
        val q = _queue.value.toMutableList()
        q.add((_index.value + 1).coerceAtMost(q.size), song)
        _queue.value = q
        _manual.value = _manual.value + song.id
        if (_index.value < 0) startAt(0, 0L)
    }

    /** after the songs already added by hand, but ahead of autoplay's, which never push it back */
    fun addToQueue(song: Song) {
        val q = _queue.value.toMutableList()
        val firstAuto = q.withIndex().firstOrNull { (i, s) -> i > _index.value && s.id in _auto.value }?.index ?: q.size
        q.add(firstAuto, song)
        _queue.value = q
        _manual.value = _manual.value + song.id
        if (_index.value < 0) startAt(0, 0L)
    }

    /** empties Up Next (the songs after the current one), keeping what's playing */
    fun clearUpNext() {
        val q = _queue.value
        if (_index.value < 0) return
        _queue.value = q.take(_index.value + 1)
        _manual.value = emptySet()
        _auto.value = emptySet()
    }

    /** jumps to a song already in the queue */
    fun playAt(i: Int) {
        if (i in _queue.value.indices) startAt(i, 0L)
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

    // a change of more than two seconds at once: a seek, a new song, a restart
    private fun jumps(): kotlinx.coroutines.flow.Flow<Long> = kotlinx.coroutines.flow.flow {
        var last = _positionMs.value
        _positionMs.collect { v -> if (kotlin.math.abs(v - last) > 2_000) emit(v); last = v }
    }

    fun seekTo(ms: Long) {
        val song = current ?: return
        // never past the end: a seek beyond it made ffmpeg stop at once, which looked like the song ending (a skip)
        val end = song.duration * 1000L
        startAt(_index.value, if (end > 0) ms.coerceIn(0, (end - 1_000).coerceAtLeast(0)) else ms.coerceAtLeast(0))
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
            // REPLAY 2.0: the radio keeps to the last song's language, and its songs are marked as autoplay's
            val have = _queue.value.map { it.id }.toHashSet()
            val radio = Search.radio(last, 50)
            val more = (runCatching { com.etclabs.replay.desktop.data.MixBook.songRadio(last, radio) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: sameLanguage(last, radio))
                .filter { it.id !in have }.take(25)
            _buffering.value = false
            if (more.isNotEmpty()) {
                _queue.value = _queue.value + more
                _auto.value = _auto.value + more.map { it.id }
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

    private fun startAt(i: Int, fromMs: Long, retry: Int = 0) {
        val previous = current
        if (previous != null && listenedMs > 0 && (i != _index.value || fromMs == 0L)) {
            val ms = listenedMs
            // "Pause listening history" in Settings: nothing is recorded while it's on
            if (!Settings.getBool("pauseHistory", false)) scope.launch { Library.recordPlay(previous, ms) }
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
            // a retry after a broken stream asks for a fresh address: the old one may have expired
            if (retry > 0) streamCache.remove(song.id)
            val url = streamUrl(song.id)
            if (song.duration <= 0 || song.artist.isBlank()) {
                val secs = lengths[song.id]
                val artist = artistsOf[song.id]
                val q = _queue.value.toMutableList()
                q.indices.filter { q[it].id == song.id }.forEach { i ->
                    var s = q[i]
                    if (s.duration <= 0 && secs != null) s = s.copy(duration = secs)
                    if (s.artist.isBlank() && artist != null) s = s.copy(artists = listOf(null to artist))
                    q[i] = s
                }
                _queue.value = q
            }
            if (ff == null || url == null) {
                _buffering.value = false
                // a song the catalogue won't stream at all (removed, or blocked in this region) is skipped with a note,
                // at most three in a row; a stream that breaks while playing is retried instead (below), never skipped
                if (ff != null && url == null && i < _queue.value.lastIndex && unplayableRun < 3) {
                    unplayableRun++
                    _error.value = "Skipped \"${song.title}\": it isn't available to play."
                    startAt(i + 1, 0L)
                    return@launch
                }
                _playing.value = false
                _error.value = if (!Tools.ready) "REPLAY's playback helpers are missing. Reinstall REPLAY." else "This song can't be played right now."
                return@launch
            }
            unplayableRun = 0
            val format = AudioFormat(44_100f, 16, 2, true, false)
            val p = ProcessBuilder(
                ff, "-hide_banner", "-loglevel", "quiet", "-reconnect", "1", "-reconnect_streamed", "1", "-reconnect_delay_max", "5",
                "-ss", "%.3f".format(java.util.Locale.ROOT, fromMs / 1000.0), "-i", url, "-vn", *audioFilterArgs(), "-f", "s16le", "-ac", "2", "-ar", "44100", "pipe:1",
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process = p
            val out = openLine(format)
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
                if (first) {
                    _buffering.value = false
                    first = false
                    // the next song's stream address is found while this one plays, so moving on doesn't wait for yt-dlp
                    prefetchNext()
                }
                out.write(buffer, 0, n)
                written += n
                val ms = written * 1000 / (44_100 * 4)
                listenedMs += (fromMs + ms) - _positionMs.value
                _positionMs.value = fromMs + ms
            }
            if (isActive) {
                out.drain()
                val reached = _positionMs.value
                val length = (current?.takeIf { it.id == song.id }?.duration ?: song.duration).coerceAtLeast(0) * 1000L
                // ffmpeg ends with an error when the stream broke (an expired address, a dropped connection)
                val failed = runCatching { p.waitFor(2, TimeUnit.SECONDS); p.exitValue() != 0 }.getOrDefault(false)
                // REPLAY 2.0: the stream ending is not always the song ending. An expired address or a dropped
                // connection ended ffmpeg early and REPLAY moved on to the next song by itself (the PC's auto-skip).
                // Now a stream that stopped well before the song's length resumes from the same place with a fresh
                // address (twice at most); if it still can't, playback pauses there and says so, and never skips.
                if (failed || (length > 0 && reached < length - EarlyEndSlackMs) || (length <= 0 && reached < 5_000)) {
                    if (retry < 2) {
                        withContext(Dispatchers.Default) { startAt(_index.value, reached, retry + 1) }
                    } else {
                        _playing.value = false
                        _error.value = "The connection dropped. Press play to carry on from here."
                        DiscordPresence.update()
                    }
                    return@launch
                }
                // the song really ended by itself; the sleep timer set to "end of song" stops here
                if (sleepAtSongEnd) {
                    sleepAtSongEnd = false
                    _sleepAt.value = null
                    _playing.value = false
                    DiscordPresence.update()
                    return@launch
                }
                withContext(Dispatchers.Default) {
                    if (_repeat.value == RepeatMode.ONE) startAt(_index.value, 0L) else next()
                }
            }
        }
    }

    // ---- REPLAY 2.0 Settings: equalizer, even volume, audio output and the sleep timer -------------------------

    /** the five equalizer bands (Hz) and their gains (dB, -12..12), saved in Settings */
    val EqBands = listOf(60, 230, 910, 3_600, 14_000)

    /** ffmpeg's audio filter for the equalizer and "Even out volume"; nothing when both are off (no extra work) */
    private fun audioFilterArgs(): Array<String> {
        val parts = ArrayList<String>()
        if (Settings.getBool("eqOn", false)) {
            EqBands.forEachIndexed { i, f ->
                val g = Settings.getFloat("eq$i", 0f).coerceIn(-12f, 12f)
                if (kotlin.math.abs(g) >= 0.5f) parts += "equalizer=f=$f:t=q:w=1:g=${"%.1f".format(java.util.Locale.ROOT, g)}"
            }
        }
        if (Settings.getBool("evenVolume", false)) parts += "dynaudnorm=f=250:g=15"
        return if (parts.isEmpty()) emptyArray() else arrayOf("-af", parts.joinToString(","))
    }

    /** the sound devices this PC can play to (the first, "System default", follows Windows' own choice) */
    fun outputs(): List<String> = listOf("System default") + runCatching {
        AudioSystem.getMixerInfo().filter { info ->
            runCatching { AudioSystem.getMixer(info).isLineSupported(javax.sound.sampled.Line.Info(SourceDataLine::class.java)) }.getOrDefault(false)
        }.map { it.name }.distinct()
    }.getOrDefault(emptyList())

    private fun openLine(format: AudioFormat): SourceDataLine {
        val wanted = Settings.get("output", "System default")
        val info = if (wanted == "System default") null else runCatching { AudioSystem.getMixerInfo().firstOrNull { it.name == wanted } }.getOrNull()
        val line = runCatching { if (info != null) AudioSystem.getSourceDataLine(format, info) else null }.getOrNull() ?: AudioSystem.getSourceDataLine(format)
        return line.apply { open(format, 44_100 * 4 / 4) }
    }

    /** a sound setting changed: the song carries on from where it is with the new sound */
    fun soundChanged() {
        if (current != null && job?.isActive == true && !paused) startAt(_index.value, _positionMs.value)
    }

    private var sleepJob: Job? = null
    private val _sleepAt = MutableStateFlow<Long?>(null)
    /** when the sleep timer pauses the music (ms since epoch), -1 for "at the end of this song", null when off */
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()
    @Volatile private var sleepAtSongEnd = false

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel(); sleepJob = null
        sleepAtSongEnd = false
        when {
            minutes == null -> _sleepAt.value = null
            minutes < 0 -> { sleepAtSongEnd = true; _sleepAt.value = -1L }
            else -> {
                _sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
                sleepJob = scope.launch { delay(minutes * 60_000L); pause(); _sleepAt.value = null }
            }
        }
    }

    /** the stream yt-dlp picks for the "Audio quality" setting: high (the best there is), normal, or data saver */
    private fun qualityFormat(): String = when (Settings.get("audioQuality", "high")) {
        "normal" -> "bestaudio[abr<=130][ext=m4a]/bestaudio[abr<=130]/bestaudio"
        "low" -> "worstaudio[abr>=40]/worstaudio/bestaudio"
        else -> "bestaudio[ext=m4a]/bestaudio"
    }

    /** the quality setting changed: addresses found for the old quality are forgotten; the playing song keeps its stream */
    fun qualityChanged() { streamCache.clear() }

    /** finds the next two songs' stream addresses ahead of time, in one yt-dlp run (only addresses; nothing is downloaded) */
    private fun prefetchNext() {
        val q = _queue.value
        warm(listOfNotNull(q.getOrNull(_index.value + 1), q.getOrNull(_index.value + 2)))
    }

    /** the song's stream address is already known (or it's downloaded), so it starts at once */
    fun isResolved(id: String): Boolean = streamCache[id]?.let { System.currentTimeMillis() - it.second < 3 * 3_600_000L } == true ||
        com.etclabs.replay.desktop.data.Downloads.fileFor(id) != null

    /** how long the last stream lookup took (for the test run) */
    @Volatile var lastLookupMs = 0L
        private set

    private val warming = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * Looks up the stream addresses of up to three [songs] in the background, in a single yt-dlp run (yt-dlp takes a few
     * seconds just to start on Windows, so one run for several songs is much cheaper than one each). Used for the next
     * songs in the queue, the first song of a collection that opens and a song the pointer rests on, so pressing play
     * starts the music at once instead of waiting for the lookup.
     */
    fun warm(songs: List<Song>) {
        val ids = songs.map { it.id }.distinct().filter { !isResolved(it) && warming.add(it) }.take(3)
        if (ids.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            try {
                val yt = Tools.ytDlp ?: return@launch
                val out = Tools.run(
                    yt, "-f", qualityFormat(), "--print", "id:%(id)s", "--print", "duration", "--print", "artist_or_channel:%(artist,creator,channel)s",
                    "--print", "urls", "--no-playlist", "--no-warnings", "--ignore-errors", *ids.map { "https://music.youtube.com/watch?v=$it" }.toTypedArray(),
                    timeoutSec = 60,
                )?.lines().orEmpty()
                var id: String? = null
                for (l in out) {
                    val line = l.trim()
                    when {
                        line.startsWith("id:") -> id = line.removePrefix("id:")
                        id == null -> {}
                        line.startsWith("artist_or_channel:") -> line.removePrefix("artist_or_channel:").substringBefore(",").removeSuffix(" - Topic").trim()
                            .takeIf { it.isNotBlank() && it != "NA" }?.let { artistsOf[id!!] = it }
                        line.startsWith("http") -> streamCache[id!!] = line to System.currentTimeMillis()
                        line.toDoubleOrNull() != null -> line.toDouble().let { if (it > 0) lengths[id!!] = it.toInt() }
                    }
                }
            } finally { warming.removeAll(ids.toSet()) }
        }
    }

    private const val EarlyEndSlackMs = 8_000L
    // each song's length in seconds as yt-dlp reports it, for songs whose search result had none
    private val lengths = ConcurrentHashMap<String, Int>()
    // each song's main artist as yt-dlp reports it, for songs whose search result had none
    private val artistsOf = ConcurrentHashMap<String, String>()

    /** the audio stream's address, asked of yt-dlp and kept for a few hours (they expire) */
    private suspend fun streamUrl(id: String): String? = withContext(Dispatchers.IO) {
        // a downloaded song plays from its file on this PC
        com.etclabs.replay.desktop.data.Downloads.fileFor(id)?.let { return@withContext it.absolutePath }
        streamCache[id]?.takeIf { System.currentTimeMillis() - it.second < 3 * 3_600_000L }?.let { return@withContext it.first }
        val yt = Tools.ytDlp ?: return@withContext null
        // the song's length comes with its address (search results often have none, and the player needs it to tell
        // a finished song from a broken stream)
        val lookupStarted = System.currentTimeMillis()
        val out = Tools.run(yt, "-f", qualityFormat(), "--print", "duration", "--print", "artist_or_channel:%(artist,creator,channel)s", "--print", "urls", "--no-playlist", "--no-warnings", "https://music.youtube.com/watch?v=$id", timeoutSec = 45)
            ?.lines().orEmpty()
        lastLookupMs = System.currentTimeMillis() - lookupStarted
        out.firstNotNullOfOrNull { it.trim().toDoubleOrNull() }?.let { if (it > 0) lengths[id] = it.toInt() }
        out.firstOrNull { it.startsWith("artist_or_channel:") }?.removePrefix("artist_or_channel:")?.substringBefore(",")?.removeSuffix(" - Topic")?.trim()
            ?.takeIf { it.isNotBlank() && it != "NA" }?.let { artistsOf[id] = it }
        val url = out.firstOrNull { it.startsWith("http") }
        url?.also { streamCache[id] = it to System.currentTimeMillis() }
    }

    fun shutdown() {
        current?.let { s -> if (listenedMs > 0) kotlinx.coroutines.runBlocking { runCatching { Library.recordPlay(s, listenedMs) } } }
        stopOutput()
        DiscordPresence.clear()
    }
}

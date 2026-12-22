// Downloads.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.data

import com.etclabs.replay.desktop.media.Tools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Songs kept on this PC for listening offline: the audio as yt-dlp gives it (m4a), in Music\REPLAY in the user's own
 * folder, with a small index beside it. A downloaded song plays from its file, with no network; removing it deletes
 * only that song's file. Two download at a time, so a big batch never swamps the connection.
 */
object Downloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)
    val folder: File get() = File(System.getProperty("user.home"), "Music/REPLAY").apply { mkdirs() }
    private val index get() = File(folder, "replay-downloads.json")

    private val _songs = MutableStateFlow(read())
    /** downloaded songs, newest first */
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    /** songs downloading now */
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()
    private val _failed = MutableStateFlow<Set<String>>(emptySet())
    val failed: StateFlow<Set<String>> = _failed.asStateFlow()

    fun isDownloaded(id: String) = _songs.value.any { it.id == id } && fileFor(id) != null

    /** the song's audio file on this PC, if it's downloaded */
    fun fileFor(id: String): File? = folder.listFiles { f -> f.isFile && f.nameWithoutExtension == id && f.extension != "part" && f.length() > 10_000 }?.firstOrNull()

    fun download(song: Song) {
        if (isDownloaded(song.id) || song.id in _busy.value) return
        _busy.value = _busy.value + song.id
        _failed.value = _failed.value - song.id
        scope.launch {
            gate.withPermit {
                val yt = Tools.ytDlp
                val ok = yt != null && Tools.run(
                    yt, "-f", "bestaudio[ext=m4a]/bestaudio", "--no-playlist", "--no-warnings", "--no-part",
                    "-o", File(folder, "${song.id}.%(ext)s").absolutePath, "https://music.youtube.com/watch?v=${song.id}", timeoutSec = 600,
                ) != null && fileFor(song.id) != null
                if (ok) {
                    _songs.value = listOf(song) + _songs.value.filter { it.id != song.id }
                    write()
                } else {
                    _failed.value = _failed.value + song.id
                }
                _busy.value = _busy.value - song.id
            }
        }
    }

    fun remove(song: Song) {
        fileFor(song.id)?.delete()
        _songs.value = _songs.value.filter { it.id != song.id }
        write()
    }

    private fun read(): List<Song> = runCatching {
        val a = JSONArray(index.readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val artists = o.getJSONArray("a").let { arr -> (0 until arr.length()).map { null to arr.getString(it) } }
            Song(o.getString("id"), o.getString("t"), artists, o.optInt("d"), o.optString("w").ifBlank { null })
        }.filter { fileFor(it.id) != null }
    }.getOrDefault(emptyList())

    @Synchronized
    private fun write() = runCatching {
        val a = JSONArray()
        _songs.value.forEach { s -> a.put(JSONObject().put("id", s.id).put("t", s.title).put("a", JSONArray(s.artists.map { it.second })).put("d", s.duration).put("w", s.thumbnail ?: "")) }
        index.writeText(a.toString())
    }
}

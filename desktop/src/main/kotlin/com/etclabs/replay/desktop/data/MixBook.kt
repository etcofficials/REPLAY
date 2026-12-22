// MixBook.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.data

import com.etclabs.replay.desktop.media.Search
import com.etclabs.replay.desktop.media.Tools
import com.etclabs.replay.intel.Catalogue
import com.etclabs.replay.intel.Gem
import com.etclabs.replay.intel.KeyValueStore
import com.etclabs.replay.intel.LanguageStore
import com.etclabs.replay.intel.Languages
import com.etclabs.replay.intel.Listen
import com.etclabs.replay.intel.Mix
import com.etclabs.replay.intel.MixLibrary
import com.etclabs.replay.intel.Mood
import com.etclabs.replay.intel.Profile
import com.etclabs.replay.intel.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * REPLAY's mixes on Windows: the shared [MixLibrary] and engine (exactly the same code as REPLAY for Android), fed with
 * the listening history, likes and account REPLAY Cloud keeps the same on both, so a mix is the same mix on the phone
 * and the PC on the same day. Made once a day in the background (kept in %APPDATA%\REPLAY\mixes.json), never touching
 * what's playing.
 */
object MixBook {
    val languages = Languages(FileLanguageStore())
    val library = MixLibrary(
        catalogue = DesktopCatalogue(),
        languages = languages,
        store = FileStore("mixes.json"),
        profile = { profile() },
        account = { Account.session.value?.userId ?: "this-pc" },
    ).also { lib -> lib.onError = { what, e -> System.err.println("REPLAY-intel: $what failed: $e") } }

    /** the languages the listener picked on Home (optional), for someone who hasn't listened enough yet */
    var pickedLanguages: Set<String>
        get() = Settings.get("pickedLanguages", "").split(',').filter { it.isNotBlank() }.toSet()
        set(v) { Settings.put("pickedLanguages", v.joinToString(",")); library.forgetRows() }

    sealed interface State {
        data object Loading : State
        data class Ready(val mixes: List<Mix>) : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(library.ready()?.let { State.Ready(it) } ?: State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    /** today's mixes (Super Mix first, then eight); [refresh] makes them again now */
    suspend fun mixes(refresh: Boolean = false): List<Mix> = withContext(Dispatchers.IO) {
        if (!refresh) library.ready()?.let { _state.value = State.Ready(it); return@withContext it }
        _state.value = State.Loading
        val built = runCatching { library.mixes(refresh, parallel = 2) }.getOrDefault(emptyList())
        _state.value = if (built.isEmpty()) State.Failed else State.Ready(built)
        built
    }

    suspend fun mood(mood: Mood): List<Track> = withContext(Dispatchers.IO) { library.mood(mood) }
    suspend fun gems(): List<Gem> = withContext(Dispatchers.IO) { library.gems() }

    /**
     * About 50 songs from the catalogue's playlists for [query] (a genre, a language): playable songs only, each song
     * once (its versions and uploads counted as one), the listener's own languages first, then the rest as found.
     */
    suspend fun collection(query: String, size: Int = 50): List<Track> = withContext(Dispatchers.IO) {
        val found = DesktopCatalogue().playlistSongs(query, 4).filter { com.etclabs.replay.intel.MixEngine.playable(it) }
        val seen = HashSet<String>()
        val unique = found.filter { seen.add(com.etclabs.replay.intel.Lexicon.base(it.title, it.artists)) }
        val mine = runCatching { library.languages().take(3).toSet() }.getOrDefault(emptySet())
        val (first, rest) = unique.partition { t -> languages.of(t)?.let { it in mine } == true }
        (first + rest).take(size)
    }
    suspend fun discover(): List<Track> = withContext(Dispatchers.IO) { library.discover() }

    /** what follows [seed] when it's picked on its own: the shared song radio ([com.etclabs.replay.intel.SongRadio]) */
    suspend fun songRadio(seed: Song, first: List<Song>? = null): List<Song> = withContext(Dispatchers.IO) {
        library.songRadio(trackOf(seed), first?.map(::trackOf)).map(::songOf)
    }

    fun songOf(t: Track): Song = Song(t.id, t.title, t.artists.map { null to it }, t.durationSec, t.artwork)
    fun trackOf(s: Song): Track = Track(s.id, s.title, s.artists.map { it.second }.filter { it.isNotBlank() }, s.duration, s.thumbnail)

    /** the listener as the synced library knows them (the same history REPLAY for Android reads) */
    /** this PC's listening profile, for the live tests (read only) */
    internal fun profileForTest(): Profile = profile()

    private fun profile(): Profile = Profile(
        history = Library.history.value.map { Listen(trackOf(it.song), it.playedAt, it.playMs) },
        liked = Library.liked.value.map(::trackOf),
        hints = pickedLanguages.toList(),
    )

    // ---- the catalogue, through yt-dlp ---------------------------------------------------------------------

    internal class DesktopCatalogue : Catalogue {
        override suspend fun radio(seed: Track): List<Track> = Search.radio(MixBook.songOf(seed), 50).map(MixBook::trackOf)

        override suspend fun findSong(query: String): Track? = Search.songs(query).firstOrNull()?.let(MixBook::trackOf)

        override suspend fun playlistSongs(query: String, playlists: Int): List<Track> = withContext(Dispatchers.IO) {
            val yt = Tools.ytDlp ?: return@withContext emptyList()
            val q = java.net.URLEncoder.encode(query, "UTF-8")
            // YouTube's search, playlists only
            val raw = Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "--playlist-end", "$playlists", "https://www.youtube.com/results?search_query=$q&sp=EgIQAw%253D%253D", timeoutSec = 40)
                ?: return@withContext emptyList()
            val ids = runCatching {
                val a = JSONObject(raw).optJSONArray("entries") ?: JSONArray()
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("id")?.takeIf { id -> id.startsWith("PL") || id.startsWith("RD") || id.startsWith("OL") || id.startsWith("VL") } }
            }.getOrDefault(emptyList()).take(playlists)
            coroutineScope {
                ids.map { id -> async { Search.playlist(id) } }.awaitAll()
            }.flatten().distinctBy { it.id }.map(MixBook::trackOf)
        }
    }

    // ---- storage -------------------------------------------------------------------------------------------

    /** one JSON file of small values, read once and written in the background after changes */
    private open class JsonFile(name: String) {
        private val f = AppDirs.file(name)
        protected val values: MutableMap<String, String> by lazy {
            runCatching { JSONObject(f.readText()) }.getOrNull()?.let { o -> o.keys().asSequence().associateWith { k -> o.opt(k).toString() }.toMutableMap() } ?: mutableMapOf()
        }
        @Volatile private var pending = false

        protected fun changed() {
            if (pending) return
            pending = true
            writer.schedule({
                pending = false
                val snapshot = synchronized(this) { JSONObject(values.toMap()).toString() }
                runCatching { f.parentFile?.mkdirs(); val tmp = java.io.File(f.path + ".tmp"); tmp.writeText(snapshot); if (!tmp.renameTo(f)) { f.writeText(snapshot); tmp.delete() } }
            }, 1_500, TimeUnit.MILLISECONDS)
        }

        companion object {
            val writer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "replay-store").apply { isDaemon = true } }
        }
    }

    private class FileStore(name: String) : JsonFile(name), KeyValueStore {
        @Synchronized override fun get(key: String): String? = values[key]
        @Synchronized override fun put(values: Map<String, String?>) {
            values.forEach { (k, v) -> if (v == null) this.values.remove(k) else this.values[k] = v }
            changed()
        }
    }

    private class FileLanguageStore : JsonFile("artist-languages.json"), LanguageStore {
        @Synchronized override fun all(): Map<String, String> = values.toMap()
        @Synchronized override fun put(artistKey: String, language: String) {
            values[artistKey] = language
            changed()
        }
    }
}

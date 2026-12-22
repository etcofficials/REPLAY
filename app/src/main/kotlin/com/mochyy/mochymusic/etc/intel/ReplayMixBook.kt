// ReplayMixBook.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import android.content.Context
import androidx.media3.common.MediaItem
import com.etclabs.replay.intel.Catalogue
import com.etclabs.replay.intel.Gem
import com.etclabs.replay.intel.KeyValueStore
import com.etclabs.replay.intel.Listen
import com.etclabs.replay.intel.Mix
import com.etclabs.replay.intel.MixLibrary
import com.etclabs.replay.intel.Mood
import com.etclabs.replay.intel.Profile
import com.etclabs.replay.intel.Taste
import com.etclabs.replay.intel.Track
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.constants.ContentLanguageKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.utils.NotRecommended
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * REPLAY 2.0's mixes on Android: REPLAY's shared [MixLibrary] and engine (exactly the same code as REPLAY for Windows),
 * fed with this phone's listening history, which REPLAY Cloud keeps the same as the computer's. Super Mix and eight
 * personal mixes, mood collections, Forgotten Gems, Discover, and the radio that follows a song picked on its own.
 *
 * Made once a day (the local date), kept on the phone, and only rebuilt when the day changes or on "Refresh". Building
 * runs in the background, two mixes at a time, and never touches what's playing or the queue.
 */
/**
 * REPLAY's recommendation work on Android: three background threads at low priority. Building mixes and Home's rows
 * (many network answers to read and score) used to run on the normal pool beside the UI, and the phone felt heavy
 * while it happened; now the UI always comes first.
 */
val Intel: kotlinx.coroutines.CoroutineDispatcher by lazy {
    java.util.concurrent.Executors.newFixedThreadPool(3) { r ->
        Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND + android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE); r.run() }, "replay-intel").apply { isDaemon = true }
    }.asCoroutineDispatcher().also { com.etclabs.replay.intel.IntelDispatchers.io = it }
}

@Singleton
class ReplayMixBook @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val account: com.mochyy.mochymusic.etc.account.EtcAccount,
) {
    // the catalogue's own song details for every song a mix or radio holds, so it plays with its artwork and album
    private val details = ConcurrentHashMap<String, MediaMetadata>()
    private val background = CoroutineScope(SupervisorJob() + Intel)

    val library: MixLibrary by lazy {
        com.etclabs.replay.intel.IntelDispatchers.io = Intel
        MixLibrary(
            catalogue = AndroidCatalogue(),
            languages = ArtistLanguages.of(context),
            store = PrefsStore(context.getSharedPreferences("etc_mix_book", Context.MODE_PRIVATE)),
            profile = { profile() },
            account = { account.session.value?.userId ?: "this-phone" },
        ).also { lib -> lib.onError = { what, e -> android.util.Log.w("REPLAY-intel", "failed: $what", e) } }
    }

    private val picks = context.getSharedPreferences("etc_mix_book", Context.MODE_PRIVATE)

    /** the languages the listener picked on Home (optional), for someone who hasn't listened enough yet */
    var pickedLanguages: Set<String>
        get() = picks.getString("picked_languages", "").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        set(v) { picks.edit().putString("picked_languages", v.joinToString(",")).apply(); library.forgetRows() }

    /** today's mixes if already made (never builds, never waits) */
    fun ready(): List<Mix>? = runCatching { library.ready() }.getOrNull()

    /** today's mixes: Super Mix first, then eight; [refresh] makes them again now */
    suspend fun mixes(refresh: Boolean = false): List<Mix> = withContext(Intel) { library.mixes(refresh, parallel = 2) }

    /** a mood collection: the mood, in this person's languages and near their taste */
    suspend fun mood(mood: Mood): List<Track> = withContext(Intel) { library.mood(mood) }

    /** old favourites not played lately, with the line each is shown with */
    suspend fun gems(): List<Gem> = withContext(Intel) { library.gems() }

    /** new songs and artists close to this person's taste */
    suspend fun discover(): List<Track> = withContext(Intel) { library.discover() }

    /**
     * What follows [seed] when it's picked on its own: REPLAY's shared song radio, grown from the catalogue's radio
     * [first] (already fetched by the player) in the song's language, near this person's taste.
     */
    suspend fun songRadio(seed: MediaMetadata, first: List<MediaItem>): List<MediaItem> = withContext(Intel) {
        val firstTracks = first.mapNotNull { item ->
            item.metadata?.let { m -> details.putIfAbsent(m.id, m); trackOf(m) }
        }
        // the profile is made in the background the first time, so the radio never waits for it
        if (library.cachedTaste() == null) background.launch { runCatching { library.taste() } }
        val byId = first.associateBy { it.mediaId }
        library.songRadio(trackOf(seed), firstTracks).map { t -> byId[t.id] ?: mediaItems(listOf(t)).first() }
    }

    /** JioSaavn items (new releases, trending) as songs REPLAY can play, found in its catalogue, six at a time */
    suspend fun playable(items: List<com.etclabs.replay.intel.SaavnItem>): List<Track> = withContext(Intel) {
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        coroutineScope { items.map { i -> async { gate.acquire(); try { runCatching { library.playable(i) }.getOrNull() } finally { gate.release() } } }.awaitAll() }
            .filterNotNull().distinctBy { it.id }
    }

    /** the songs of [tracks] ready to play */
    fun mediaItems(tracks: List<Track>): List<MediaItem> = tracks.map { t ->
        (details[t.id] ?: MediaMetadata(id = t.id, title = t.title, artists = t.artists.map { MediaMetadata.Artist(null, it) }, duration = t.durationSec, thumbnailUrl = t.artwork)).toMediaItem()
    }

    private fun trackOf(m: MediaMetadata) = Track(m.id, m.title, m.artists.map { it.name }, m.duration.coerceAtLeast(0), m.thumbnailUrl)

    // ---- the profile ---------------------------------------------------------------------------------------

    /** the last year of listening (REPLAY Cloud keeps it the same on every device), likes, dislikes and chosen language */
    private suspend fun profile(): Profile = withContext(Intel) {
        val db = database.openHelper.readableDatabase
        val since = System.currentTimeMillis() - 365L * Taste.DayMs
        val events = db.query("SELECT songId, timestamp, playTime FROM event WHERE timestamp >= ? ORDER BY timestamp DESC LIMIT 5000", arrayOf<Any>(since))
            .use { c -> buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getLong(1), c.getLong(2))) } }
        val likedIds = db.query("SELECT id FROM song WHERE liked = 1 ORDER BY likedDate DESC LIMIT 400")
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        val ids = (events.map { it.first } + likedIds).distinct()
        val songs = ids.chunked(500).flatMap { database.getSongsByIds(it) }.associateBy { it.id }
        fun track(id: String): Track? = songs[id]?.let { s ->
            Track(s.id, s.song.title, s.artists.map { it.name }, s.song.duration.coerceAtLeast(0), s.song.thumbnailUrl)
        }
        Profile(
            history = events.mapNotNull { (id, at, ms) -> track(id)?.let { Listen(it, at, ms) } },
            liked = likedIds.mapNotNull(::track),
            dislikedIds = NotRecommended.songs,
            hints = (pickedLanguages.toList() + listOfNotNull(languageName(context.dataStore.get(ContentLanguageKey, "")))).distinct(),
        )
    }

    // ---- the catalogue -------------------------------------------------------------------------------------

    private inner class AndroidCatalogue : Catalogue {
        override suspend fun radio(seed: Track): List<Track> {
            if (seed.id.startsWith("LOCAL_")) return emptyList()
            val page = CatalogBackend.next(WatchEndpoint(videoId = seed.id, playlistId = "RDAMVM${seed.id}")).getOrNull() ?: return emptyList()
            return page.items.mapNotNull(::trackOf).filter { it.id != seed.id }
        }

        override suspend fun findSong(query: String): Track? =
            CatalogBackend.search(query, SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty().filterIsInstance<SongItem>().firstOrNull()?.let(::trackOf)

        override suspend fun playlistSongs(query: String, playlists: Int): List<Track> {
            suspend fun find(filter: SearchFilter) = CatalogBackend.search(query, filter).getOrNull()?.items.orEmpty().filterIsInstance<PlaylistItem>()
            val found = find(SearchFilter.FILTER_FEATURED_PLAYLIST).ifEmpty { find(SearchFilter.FILTER_COMMUNITY_PLAYLIST) }.take(playlists)
            return coroutineScope {
                found.map { p -> async { CatalogBackend.playlist(p.id).getOrNull()?.songs.orEmpty().take(80) } }.awaitAll()
            }.flatten().mapNotNull(::trackOf).distinctBy { it.id }
        }

        private fun trackOf(s: SongItem): Track? {
            if (s.title.isBlank() || s.artists.isEmpty()) return null
            val meta = runCatching { s.toMediaMetadata() }.getOrNull()
            if (meta != null) details[s.id] = meta
            return Track(s.id, s.title, s.artists.map { it.name }, s.duration ?: 0, s.thumbnail)
        }
    }

    private class PrefsStore(private val prefs: android.content.SharedPreferences) : KeyValueStore {
        override fun get(key: String): String? = prefs.getString(key, null)
        override fun put(values: Map<String, String?>) {
            val e = prefs.edit()
            values.forEach { (k, v) -> if (v == null) e.remove(k) else e.putString(k, v) }
            e.apply()
        }
    }

    companion object {
        /** the content language the person picked, as the catalogue's language name, when it's one REPLAY can match */
        fun languageName(code: String?): String? = when (code?.lowercase()?.substringBefore('-')) {
            "hi" -> "hindi"; "pa" -> "punjabi"; "en" -> "english"; "ta" -> "tamil"; "te" -> "telugu"; "bn" -> "bengali"
            "mr" -> "marathi"; "gu" -> "gujarati"; "kn" -> "kannada"; "ml" -> "malayalam"; "ur" -> "urdu"; "es" -> "spanish"
            "ko" -> "korean"; "ja" -> "japanese"
            else -> null
        }
    }
}

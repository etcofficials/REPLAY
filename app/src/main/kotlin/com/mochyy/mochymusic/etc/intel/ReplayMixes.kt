// ReplayMixes.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import android.content.Context
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.etc.EtcIntelTimeOfDayKey
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.module.catalog.ChartsPage
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.utils.PreferencesCache
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/** the mixes REPLAY Intelligence makes */
enum class MixKind { Daylist, SuperMix, Familiar, Discoveries, Romance, Calm, Mood, Query }

/** one made mix: what it is, why, and its songs (real catalogue or library songs, never invented) */
data class ReplayMix(
    val kind: MixKind,
    val title: String,
    val subtitle: String,
    val songs: List<MediaItem>,
    val artwork: List<String>,
    /** for a mood mix, the catalogue category it came from */
    val moodTitle: String? = null,
)

/** how making a mix went: made, not enough real data to make it (a fair answer), or it failed (network, timeout) */
sealed interface MixResult {
    data class Ready(val mix: ReplayMix) : MixResult
    data object NotEnough : MixResult
    data class Failed(val reason: String) : MixResult
}

/** one suggested song and the real reason it's suggested (the song it's like, or the catalogue shelf it's from) */
data class Suggestion(val item: MediaItem, val reason: String)

/** a part of the day, for the Daylist */
enum class DayPart(val from: Int, val to: Int) {
    Morning(5, 11), Afternoon(12, 16), Evening(17, 21), LateNight(22, 4);

    fun contains(hour: Int) = if (from <= to) hour in from..to else hour >= from || hour <= to

    companion object {
        fun of(hour: Int) = entries.first { it.contains(hour) }
    }
}

/**
 * The mixes on REPLAY's home: Daylist, Super Mix, Mix 1 (familiar favourites), Mix 2 (discoveries), the Romance Daylist,
 * Calm & Relax, and a mix for any mood the catalogue offers. Library mixes come from the play history and likes on this
 * phone; discoveries come from the catalogue's own radios and mood playlists, ranked by REPLAY Intelligence. A mix
 * that hasn't got enough real data to stand on isn't made (the home shows a way to tell REPLAY what you like instead).
 */
@Singleton
class ReplayMixes @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val intel: ReplayIntelligence,
) {
    // the lock guards only the cache and the list of mixes being made, never the making itself: Super Mix makes Mix 2
    // through get() while it's being made, and holding a lock across that waited on itself forever (every later mix
    // page then loaded for ever)
    private val mutex = Mutex()
    private val cache = HashMap<String, Pair<Long, ReplayMix?>>()
    private val making = SingleFlight<String, MixResult>(CoroutineScope(SupervisorJob() + Dispatchers.IO))

    /** how many plays the history needs before a library mix means anything */
    val enoughHistory: Int = 12

    suspend fun historySize(): Int = withContext(Dispatchers.IO) {
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM event").use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /** a mix, from the cache while it's fresh (library mixes 2 h, catalogue ones 6 h); [refresh] makes a new one now */
    suspend fun get(kind: MixKind, mood: String? = null, refresh: Boolean = false): ReplayMix? =
        (result(kind, mood, refresh) as? MixResult.Ready)?.mix

    /**
     * A mix with how it went. The same mix asked for twice at once is made once; a mix that couldn't be made because of
     * an error or a timeout (45 s) isn't cached, so trying again tries again; "not enough data" is cached like a mix.
     */
    suspend fun result(kind: MixKind, mood: String? = null, refresh: Boolean = false): MixResult {
        val key = "$kind:${mood.orEmpty()}:${if (kind == MixKind.Daylist) DayPart.of(LocalTime.now().hour) else ""}"
        val ttl = if (kind == MixKind.Familiar || kind == MixKind.Daylist) 2 * HourMs else 6 * HourMs
        if (!refresh) mutex.withLock {
            cache[key]?.let { (at, mix) ->
                if (System.currentTimeMillis() - at < ttl) return if (mix != null) MixResult.Ready(mix) else MixResult.NotEnough
            }
        }
        val outcome = making.run(key) { make(kind, mood, refresh) }
        mutex.withLock {
            when (outcome) {
                is MixResult.Ready -> cache[key] = System.currentTimeMillis() to outcome.mix
                MixResult.NotEnough -> cache[key] = System.currentTimeMillis() to null
                is MixResult.Failed -> Unit
            }
        }
        return outcome
    }

    private suspend fun make(kind: MixKind, mood: String?, refresh: Boolean): MixResult {
        val made = runCatching {
            withTimeout(MakeTimeoutMs) {
                when (kind) {
                MixKind.Familiar -> familiar()
                MixKind.Discoveries -> discoveries()
                MixKind.SuperMix -> superMix()
                MixKind.Daylist -> daylist(refresh)
                MixKind.Romance -> moodMix(listOf("romance", "romantic", "love"), MixKind.Romance)
                MixKind.Calm -> moodMix(listOf("chill", "relax", "calm", "sleep"), MixKind.Calm)
                MixKind.Mood -> mood?.let { moodMix(listOf(it.lowercase()), MixKind.Mood) }
                MixKind.Query -> mood?.let { queryMix(it) }
                }
            }
        }
        return made.fold(
            onSuccess = { mix -> if (mix != null) MixResult.Ready(mix) else MixResult.NotEnough },
            onFailure = { e ->
                if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                Timber.tag(Tag).w(e, "couldn't make %s", kind)
                MixResult.Failed(if (e is kotlinx.coroutines.TimeoutCancellationException) "timeout" else e.javaClass.simpleName)
            },
        )
    }

    // ---- library mixes ------------------------------------------------------------------------------

    /** Mix 1: the songs this phone plays most lately, plus liked songs, spread so no artist crowds it */
    private suspend fun familiar(): ReplayMix? = withContext(Dispatchers.IO) {
        if (!intel.enabled || historySize() < enoughHistory) return@withContext null
        val ids = topSongIds(days = 90, limit = 80) + likedSongIds(limit = 40)
        val songs = loadSongs(ids.distinct()).filterDisliked()
        val spread = spreadArtists(songs, perArtist = 3).take(30).shuffled(kotlin.random.Random(dayOfYear()))
        if (spread.size < 8) return@withContext null
        ReplayMix(MixKind.Familiar, text(MixKind.Familiar), subtitleFamiliar(spread), spread, artworkOf(spread))
    }

    /** Mix 2: songs never played here, from the radios of favourite songs, ranked by taste */
    private suspend fun discoveries(): ReplayMix? = withContext(Dispatchers.IO) {
        if (!intel.enabled) return@withContext null
        val seeds = topSongIds(days = 60, limit = 6).ifEmpty { likedSongIds(limit = 6) }
        if (seeds.isEmpty()) return@withContext null
        val played = playedIds()
        val pool = radios(seeds.take(3)).filter { it.mediaId !in played }
        val anchors = loadSongs(seeds).map { intel.signalOf(it) }
        val ranked = Intelligence.rerank(pool.map { intel.signalOf(it) }, SessionState(anchors = anchors), intel.taste(), Continuity.Discover, 0.8f)
        val byId = pool.associateBy { it.mediaId }
        val songs = Intelligence.capArtists(ranked.map { it.track }, 2).mapNotNull { byId[it.id] }.take(25)
        if (songs.size < 8) return@withContext null
        ReplayMix(MixKind.Discoveries, text(MixKind.Discoveries), textDiscoveriesSubtitle(), songs, artworkOf(songs))
    }

    /** Super Mix: favourites, discoveries and recently loved songs in one, ordered so each song leads into the next */
    private suspend fun superMix(): ReplayMix? = withContext(Dispatchers.IO) {
        if (!intel.enabled || historySize() < enoughHistory) return@withContext null
        val favourites = loadSongs(topSongIds(days = 120, limit = 40)).filterDisliked()
        val loved = loadSongs(likedSongIds(limit = 20, sinceDays = 45)).filterDisliked()
        val found = get(MixKind.Discoveries)?.songs.orEmpty()
        val pool = (spreadArtists(favourites, 2).take(16) + loved.take(6) + found.take(10)).distinctBy { it.mediaId }
        if (pool.size < 10) return@withContext null
        val songs = smoothOrder(pool)
        ReplayMix(MixKind.SuperMix, text(MixKind.SuperMix), textSuperSubtitle(), songs, artworkOf(songs))
    }

    /** Daylist: what this phone plays at this time of day (when allowed), with a few discoveries of the same kind */
    private suspend fun daylist(refresh: Boolean): ReplayMix? = withContext(Dispatchers.IO) {
        if (!intel.enabled || historySize() < enoughHistory) return@withContext null
        val useTime = PreferencesCache.current(context.dataStore)[EtcIntelTimeOfDayKey] ?: true
        val part = DayPart.of(LocalTime.now().hour)
        val inPart = if (useTime) topSongIdsAt(part, days = 60, limit = 40) else emptyList()
        val base = (inPart.takeIf { it.size >= 10 } ?: topSongIds(days = 21, limit = 40))
        val favourites = loadSongs(base).filterDisliked()
        if (favourites.size < 6) return@withContext null
        val seedOrder = if (refresh) favourites.shuffled() else favourites
        val played = playedIds()
        val extra = radios(seedOrder.take(2).map { it.mediaId }).filter { it.mediaId !in played }.take(12)
        val songs = smoothOrder((spreadArtists(favourites, 3).take(20) + extra).distinctBy { it.mediaId }).take(30)
        val title = daylistTitle(if (useTime && inPart.size >= 10) part else null)
        ReplayMix(MixKind.Daylist, title, textDaylistSubtitle(), songs, artworkOf(songs))
    }

    // ---- catalogue mood mixes -----------------------------------------------------------------------

    /**
     * A mood mix: the catalogue's own playlists for that mood (Romance, Chill and so on, as YouTube Music curates them),
     * ranked toward the artists this phone listens to, never past what the person asked not to hear.
     */
    private suspend fun moodMix(names: List<String>, kind: MixKind): ReplayMix? = withContext(Dispatchers.IO) {
        val categories = CatalogBackend.moodAndGenres().getOrNull().orEmpty().flatMap { it.items }
        val category = names.firstNotNullOfOrNull { name -> categories.firstOrNull { it.title.lowercase() == name } }
            ?: names.firstNotNullOfOrNull { name -> categories.firstOrNull { it.title.lowercase().contains(name) } }
            ?: return@withContext null
        val browse = CatalogBackend.browse(category.endpoint.browseId, category.endpoint.params).getOrNull() ?: return@withContext null
        val playlists = browse.items.flatMap { it.items }.filterIsInstance<PlaylistItem>().take(4)
        val songs = playlists.flatMap { p -> CatalogBackend.playlist(p.id).getOrNull()?.songs.orEmpty().take(40) }
            .distinctBy { it.id }
            .map(SongItem::toMediaItem)
        if (songs.isEmpty()) return@withContext null
        val picked = rankForTaste(songs)
        if (picked.size < 6) return@withContext null
        val title = when (kind) {
            MixKind.Romance -> text(MixKind.Romance)
            MixKind.Calm -> text(MixKind.Calm)
            else -> category.title
        }
        ReplayMix(kind, title, textMoodSubtitle(category.title), picked, artworkOf(picked), moodTitle = category.title)
    }

    /** catalogue songs ranked toward this phone's taste, artists spread, never what the person asked not to hear */
    private suspend fun rankForTaste(songs: List<MediaItem>, take: Int = 30): List<MediaItem> {
        val taste = intel.taste()
        val ranked = if (intel.enabled) {
            Intelligence.rerank(songs.map { intel.signalOf(it) }, SessionState(anchors = emptyList()), taste, Continuity.Discover, 0.8f)
                .sortedByDescending { s -> s.track.artistKeys.maxOfOrNull { taste.artistAffinity[it] ?: 0f } ?: 0f }
                .map { it.track }
        } else {
            songs.map { intel.signalOf(it) }.filter { it.id !in taste.dislikedSongs }
        }
        val byId = songs.associateBy { it.mediaId }
        return Intelligence.capArtists(ranked, 2).mapNotNull { byId[it.id] }.take(take)
    }

    /**
     * An AI playlist: REPLAY Intelligence's mix for a theme ("Phonk", "Punjabi", "Lo-fi", or words someone types). The
     * songs come from the catalogue's mood or genre category of that name when there is one, otherwise from the
     * catalogue playlists that match the words; REPLAY Intelligence then ranks them toward this phone's taste and spreads
     * the artists. No match in the catalogue, no mix: nothing is made up.
     */
    private suspend fun queryMix(query: String): ReplayMix? = withContext(Dispatchers.IO) {
        val words = query.trim().take(60)
        if (words.isEmpty()) return@withContext null
        moodMix(listOf(words.lowercase()), MixKind.Query)?.let { mix ->
            return@withContext mix.copy(title = words, subtitle = textQuerySubtitle(words), moodTitle = words)
        }
        suspend fun playlists(filter: SearchFilter) =
            CatalogBackend.search(words, filter).getOrNull()?.items.orEmpty().filterIsInstance<PlaylistItem>()
        val found = playlists(SearchFilter.FILTER_FEATURED_PLAYLIST).ifEmpty { playlists(SearchFilter.FILTER_COMMUNITY_PLAYLIST) }.take(3)
        val songs = found.flatMap { p -> CatalogBackend.playlist(p.id).getOrNull()?.songs.orEmpty().take(40) }
            .distinctBy { it.id }
            .map(SongItem::toMediaItem)
            .filterDisliked()
        val picked = rankForTaste(songs)
        if (picked.size < 6) return@withContext null
        ReplayMix(MixKind.Query, words, textQuerySubtitle(words), picked, artworkOf(picked), moodTitle = words)
    }

    // ---- suggestions --------------------------------------------------------------------------------

    @Volatile private var suggestionCache: Pair<Long, List<Suggestion>>? = null

    /** Suggested for You, or empty when there's nothing (see [suggestionsResult] for why) */
    suspend fun suggestions(refresh: Boolean = false): List<Suggestion> =
        (suggestionsResult(refresh) as? com.mochyy.mochymusic.etc.home.Fetched.Ok)?.value.orEmpty()

    /**
     * Songs to suggest on Home, each with the reason it's there, from the very first session. Two pools, blended
     * ([blendSuggestions], three personal to two discovery, at most two songs per artist):
     * - personal, for someone with listening, likes or playlists here: the catalogue's radio of the songs they play
     *   most lately ("Because you play ..."), else of their liked songs, else of their playlists' songs. Songs already
     *   played here are left out, so it's always new music near their taste, never their own history back;
     * - discovery, which needs no history at all: real catalogue picks: the song shelves of its home feed, its top and
     *   trending charts (as the catalogue ranks them), and a playlist from each of a few of its moods and genres
     *   (rotating each day). Again only songs not played here, ranked toward this phone's taste when there is one.
     * Cached for 2 hours; [refresh] makes them again. When nothing at all comes back, the answer is why: no connection,
     * an error from the music source, or a source with nothing to give; never "check your connection" for everything.
     */
    suspend fun suggestionsResult(refresh: Boolean = false): com.mochyy.mochymusic.etc.home.Fetched<List<Suggestion>> = withContext(Dispatchers.IO) {
        if (!refresh) suggestionCache?.let { (at, list) ->
            if (System.currentTimeMillis() - at < 2 * HourMs && list.isNotEmpty()) return@withContext com.mochyy.mochymusic.etc.home.Fetched.Ok(list)
        }
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        val personal = try {
            personalSuggestions()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors += e
            Timber.tag(Tag).w(e, "personal suggestions failed")
            emptyList()
        }
        val discovery = try {
            discoverySuggestions(errors)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors += e
            Timber.tag(Tag).w(e, "discovery suggestions failed")
            emptyList()
        }
        val made = blendSuggestions(personal, discovery, idOf = { it.item.mediaId }, artistOf = { it.item.mediaMetadata.artist?.toString().orEmpty() })
        Timber.tag(Tag).i("suggestions: %d personal + %d discovery -> %d (errors: %s)", personal.size, discovery.size, made.size, errors.joinToString { it.javaClass.simpleName })
        if (made.isNotEmpty()) {
            suggestionCache = System.currentTimeMillis() to made
            com.mochyy.mochymusic.etc.home.Fetched.Ok(made)
        } else {
            com.mochyy.mochymusic.etc.home.Fetched.Problem(com.mochyy.mochymusic.etc.home.problemOf(errors.toList()))
        }
    }

    private suspend fun personalSuggestions(): List<Suggestion> {
        val played = topSongIds(days = 30, limit = 4)
        val liked = likedSongIds(limit = 4)
        val (seedIds, because) = when {
            played.isNotEmpty() -> played to com.mochyy.mochymusic.R.string.etc_suggest_because_play
            liked.isNotEmpty() -> liked to com.mochyy.mochymusic.R.string.etc_suggest_because_liked
            else -> playlistSongIds(limit = 4) to com.mochyy.mochymusic.R.string.etc_suggest_from_playlists
        }
        val seeds = loadSongs(seedIds).filter { !it.mediaId.startsWith("LOCAL_") }.take(3)
        if (seeds.isEmpty()) return emptyList()
        val heard = playedIds()
        val reasons = HashMap<String, String>()
        val pool = seeds.flatMap { seed ->
            val name = if (because == com.mochyy.mochymusic.R.string.etc_suggest_because_liked) seed.mediaMetadata.title?.toString().orEmpty()
            else seed.mediaMetadata.artist?.toString().orEmpty()
            val reason = context.getString(because, name)
            radios(listOf(seed.mediaId)).filter { it.mediaId !in heard && it.mediaId != seed.mediaId }.onEach { reasons.putIfAbsent(it.mediaId, reason) }
        }.distinctBy { it.mediaId }.filterDisliked()
        val anchors = seeds.map { intel.signalOf(it) }
        val ranked = Intelligence.rerank(pool.map { intel.signalOf(it) }, SessionState(anchors = anchors), intel.taste(), Continuity.Discover, 0.7f)
        val byId = pool.associateBy { it.mediaId }
        return Intelligence.capArtists(ranked.map { it.track }, 2).mapNotNull { t -> byId[t.id]?.let { Suggestion(it, reasons[t.id].orEmpty()) } }.take(20)
    }

    /**
     * Real catalogue songs for anyone, history or not (see [suggestionsResult]). Sources are tried in turn until there
     * are enough: the home feed's song shelves, the charts' top and trending songs, then a playlist from each of three
     * moods or genres picked by the day. Failures are added to [errors] so the caller can say what went wrong.
     */
    private suspend fun discoverySuggestions(errors: MutableList<Throwable>): List<Suggestion> {
        val heard = playedIds()
        val pool = LinkedHashMap<String, Suggestion>()
        fun add(songs: List<SongItem>, reason: String) {
            for (song in songs) if (song.id !in heard && song.id !in pool) pool[song.id] = Suggestion(song.toMediaItem(), reason)
        }
        // 1. the catalogue's own home feed
        com.mochyy.mochymusic.etc.home.CatalogCache.home()?.sections.orEmpty()
            .forEach { section -> add(section.items.filterIsInstance<SongItem>(), section.title) }
        Timber.tag(Tag).d("discovery: %d from the home feed", pool.size)
        // 2. its charts: what it ranks as top and trending
        if (pool.size < DiscoveryWanted) {
            CatalogBackend.getChartsPage().onFailure { errors += it }.getOrNull()?.sections.orEmpty()
                .filter { it.chartType == ChartsPage.ChartType.TRENDING || it.chartType == ChartsPage.ChartType.TOP }
                .forEach { chart -> add(chart.items.filterIsInstance<SongItem>().take(20), chart.title) }
            Timber.tag(Tag).d("discovery: %d after charts", pool.size)
        }
        // 3. a playlist from each of a few of its moods and genres, a different few each day
        if (pool.size < DiscoveryWanted) {
            val categories = CatalogBackend.moodAndGenres().onFailure { errors += it }.getOrNull().orEmpty().flatMap { it.items }
            if (categories.isNotEmpty()) {
                val step = (categories.size / 3).coerceAtLeast(1)
                val first = dayOfYear() % categories.size
                val picks = (0 until 3).map { categories[(first + it * step) % categories.size] }.distinctBy { it.title }
                for (category in picks) {
                    if (pool.size >= DiscoveryWanted) break
                    val page = CatalogBackend.browse(category.endpoint.browseId, category.endpoint.params).onFailure { errors += it }.getOrNull() ?: continue
                    val playlist = page.items.flatMap { it.items }.filterIsInstance<PlaylistItem>().firstOrNull() ?: continue
                    val songs = CatalogBackend.playlist(playlist.id).onFailure { errors += it }.getOrNull()?.songs.orEmpty().take(15)
                    add(songs, context.getString(com.mochyy.mochymusic.R.string.etc_suggest_from_category, category.title))
                }
            }
            Timber.tag(Tag).d("discovery: %d after moods and genres", pool.size)
        }
        val found = pool.values.toList().filterSuggestionsDisliked()
        if (found.isEmpty()) return emptyList()
        // toward this phone's taste when it has one, artists spread
        val ranked = rankForTaste(found.map { it.item }, take = found.size)
        val byId = found.associateBy { it.item.mediaId }
        return ranked.mapNotNull { byId[it.mediaId] }
    }

    private suspend fun List<Suggestion>.filterSuggestionsDisliked(): List<Suggestion> {
        val keep = map { it.item }.filterDisliked().map { it.mediaId }.toSet()
        return filter { it.item.mediaId in keep }
    }

    private fun playlistSongIds(limit: Int): List<String> = db().query(
        "SELECT m.songId FROM playlist_song_map m JOIN playlist p ON p.id = m.playlistId ORDER BY p.lastUpdateTime DESC, m.position LIMIT ?",
        arrayOf<Any>(limit),
    ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** the catalogue's moods and genres, for the mood picker */
    suspend fun moods(): List<Pair<String, List<String>>> = withContext(Dispatchers.IO) {
        CatalogBackend.moodAndGenres().getOrNull().orEmpty().map { group -> group.title to group.items.map { it.title } }
    }

    // ---- saving ---------------------------------------------------------------------------------------

    /** keeps a mix as an ordinary playlist; the songs go into the library first so the playlist can hold them */
    suspend fun save(mix: ReplayMix, name: String): String = withContext(Dispatchers.IO) {
        val playlist = PlaylistEntity(name = name)
        database.query {
            insert(playlist)
            mix.songs.forEachIndexed { index, item ->
                item.metadata?.let { insert(it) }
                insert(PlaylistSongMap(songId = item.mediaId, playlistId = playlist.id, position = index))
            }
        }
        playlist.id
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private fun db() = database.openHelper.readableDatabase

    private fun topSongIds(days: Int, limit: Int): List<String> {
        val since = System.currentTimeMillis() - days * DayMs
        return db().query(
            "SELECT songId, SUM(playTime) AS t FROM event WHERE timestamp >= ? GROUP BY songId ORDER BY t DESC LIMIT ?",
            arrayOf<Any>(since, limit),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    private fun topSongIdsAt(part: DayPart, days: Int, limit: Int): List<String> {
        val since = System.currentTimeMillis() - days * DayMs
        // the hour of each play in this phone's time zone
        val offsetMs = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
        val hour = "((timestamp + $offsetMs) / 3600000) % 24"
        val window = if (part.from <= part.to) "$hour BETWEEN ${part.from} AND ${part.to}" else "($hour >= ${part.from} OR $hour <= ${part.to})"
        return db().query(
            "SELECT songId, SUM(playTime) AS t FROM event WHERE timestamp >= ? AND $window GROUP BY songId ORDER BY t DESC LIMIT ?",
            arrayOf<Any>(since, limit),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    private fun likedSongIds(limit: Int, sinceDays: Int? = null): List<String> {
        val since = sinceDays?.let { System.currentTimeMillis() - it * DayMs }
        val sql = if (since != null) "SELECT id FROM song WHERE liked = 1 AND likedDate >= $since ORDER BY likedDate DESC LIMIT $limit"
        else "SELECT id FROM song WHERE liked = 1 ORDER BY likedDate DESC LIMIT $limit"
        return db().query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    private fun playedIds(): Set<String> = db().query("SELECT DISTINCT songId FROM event").use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    private suspend fun loadSongs(ids: List<String>): List<MediaItem> {
        if (ids.isEmpty()) return emptyList()
        val byId = database.getSongsByIds(ids).associateBy { it.id }
        return ids.mapNotNull { byId[it]?.toMediaItem() }
    }

    // the catalogue's radio for each seed, songs only once
    private suspend fun radios(seeds: List<String>): List<MediaItem> = seeds.filter { !it.startsWith("LOCAL_") }.flatMap { seed ->
        runCatching { YouTubeQueue(WatchEndpoint(videoId = seed, playlistId = "RDAMVM$seed")).getInitialStatus().items }
            .getOrDefault(emptyList())
            .also { intel.recordRadio(seed, it) }
    }.distinctBy { it.mediaId }

    private val relatedCache = object : LinkedHashMap<String, Pair<Long, List<MediaItem>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<MediaItem>>>?) = size > 12
    }

    /**
     * Songs that belong with [seed] for the Now Playing panel: the catalogue's radio for the song, without what's disliked,
     * without the song itself or anything already queued, re-ranked by REPLAY Intelligence for this person's taste and the
     * session, no more than two per artist. Made once per song for half an hour (the panel asks only while it is open), and
     * never invented: when the catalogue gives nothing the list is empty.
     */
    suspend fun related(seed: MediaItem, queued: Set<String>, limit: Int = 12): List<MediaItem> = withContext(Dispatchers.IO) {
        val id = seed.mediaId
        if (id.isBlank() || id.startsWith("LOCAL_")) return@withContext emptyList()
        val cached = synchronized(relatedCache) { relatedCache[id]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000L }?.second }
        val pool = cached ?: runCatching {
            YouTubeQueue(WatchEndpoint(videoId = id, playlistId = "RDAMVM$id")).getInitialStatus().items
        }.getOrDefault(emptyList()).distinctBy { it.mediaId }.also { fresh ->
            if (fresh.isNotEmpty()) synchronized(relatedCache) { relatedCache[id] = System.currentTimeMillis() to fresh }
        }
        val fresh = pool.filter { it.mediaId != id && it.mediaId !in queued }.filterDisliked()
        spreadArtists(intel.rerank(fresh) { null }, perArtist = 2).take(limit)
    }

    private suspend fun List<MediaItem>.filterDisliked(): List<MediaItem> {
        val taste = intel.taste()
        return filter { item -> item.mediaId !in taste.dislikedSongs && intel.signalOf(item).artistKeys.none { it in taste.dislikedArtists } }
    }

    private fun spreadArtists(items: List<MediaItem>, perArtist: Int): List<MediaItem> {
        val byId = items.associateBy { it.mediaId }
        return Intelligence.capArtists(items.map { intel.signalOf(it) }, perArtist).mapNotNull { byId[it.id] }
    }

    /** each next song the closest to the last few, so a mix moves rather than jumps */
    private suspend fun smoothOrder(items: List<MediaItem>): List<MediaItem> {
        if (items.size < 3) return items
        val taste = intel.taste()
        val left = items.toMutableList()
        val out = mutableListOf(left.removeAt(0))
        while (left.isNotEmpty()) {
            val session = SessionState(anchors = out.takeLast(3).map { intel.signalOf(it) })
            val next = left.maxByOrNull { c -> Intelligence.score(intel.signalOf(c), session, taste).score - if (intel.signalOf(c).artistKeys.any { it in session.artistWeights }) 0.2f else 0f }!!
            left.remove(next)
            out += next
        }
        return out
    }

    private fun artworkOf(items: List<MediaItem>) = items.mapNotNull { it.mediaMetadata.artworkUri?.toString() }.distinct().take(4)

    private fun dayOfYear() = LocalDateTime.now().dayOfYear

    private fun text(kind: MixKind): String = context.getString(
        when (kind) {
            MixKind.Familiar -> com.mochyy.mochymusic.R.string.etc_mix_familiar
            MixKind.Discoveries -> com.mochyy.mochymusic.R.string.etc_mix_discoveries
            MixKind.SuperMix -> com.mochyy.mochymusic.R.string.etc_mix_super
            MixKind.Romance -> com.mochyy.mochymusic.R.string.etc_mix_romance
            MixKind.Calm -> com.mochyy.mochymusic.R.string.etc_mix_calm
            MixKind.Daylist, MixKind.Mood, MixKind.Query -> com.mochyy.mochymusic.R.string.etc_mix_daylist
        },
    )

    private fun subtitleFamiliar(items: List<MediaItem>): String {
        val artists = items.flatMap { intel.signalOf(it).artists }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
        return context.getString(com.mochyy.mochymusic.R.string.etc_mix_familiar_sub, artists.joinToString(", "))
    }

    private fun textDiscoveriesSubtitle() = context.getString(com.mochyy.mochymusic.R.string.etc_mix_discoveries_sub)
    private fun textSuperSubtitle() = context.getString(com.mochyy.mochymusic.R.string.etc_mix_super_sub)
    private fun textDaylistSubtitle() = context.getString(com.mochyy.mochymusic.R.string.etc_mix_daylist_sub)
    private fun textMoodSubtitle(category: String) = context.getString(com.mochyy.mochymusic.R.string.etc_mix_mood_sub, category)
    private fun textQuerySubtitle(words: String) = context.getString(com.mochyy.mochymusic.R.string.etc_mix_query_sub, words)

    /**
     * The Daylist's name is the part of the day its songs are played in here ("Your Morning", "Late Night"…). It claims
     * no mood the history can't show: a song's mood isn't something the catalogue tells REPLAY.
     */
    private fun daylistTitle(part: DayPart?): String {
        val res = when (part) {
            DayPart.Morning -> com.mochyy.mochymusic.R.string.etc_day_morning
            DayPart.Afternoon -> com.mochyy.mochymusic.R.string.etc_day_afternoon
            DayPart.Evening -> com.mochyy.mochymusic.R.string.etc_day_evening
            DayPart.LateNight -> com.mochyy.mochymusic.R.string.etc_day_late
            null -> com.mochyy.mochymusic.R.string.etc_mix_daylist
        }
        return context.getString(res)
    }

    private companion object {
        const val Tag = "ReplayMixes"
        const val MakeTimeoutMs = 45_000L
        /** enough catalogue songs for a varied row once blended and spread by artist */
        const val DiscoveryWanted = 40
        const val HourMs = 3_600_000L
        const val DayMs = 86_400_000L
    }
}

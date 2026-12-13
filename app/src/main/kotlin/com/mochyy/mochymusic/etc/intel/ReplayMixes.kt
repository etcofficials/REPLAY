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
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.utils.PreferencesCache
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/** the mixes REPLAY Intelligence makes */
enum class MixKind { Daylist, SuperMix, Familiar, Discoveries, Romance, Calm, Mood }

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
    private val mutex = Mutex()
    private val cache = HashMap<String, Pair<Long, ReplayMix?>>()

    /** how many plays the history needs before a library mix means anything */
    val enoughHistory: Int = 12

    suspend fun historySize(): Int = withContext(Dispatchers.IO) {
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM event").use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /** a mix, from the cache while it's fresh (library mixes 2 h, catalogue ones 6 h); [refresh] makes a new one now */
    suspend fun get(kind: MixKind, mood: String? = null, refresh: Boolean = false): ReplayMix? = mutex.withLock {
        val key = "$kind:${mood.orEmpty()}:${if (kind == MixKind.Daylist) DayPart.of(LocalTime.now().hour) else ""}"
        val ttl = if (kind == MixKind.Familiar || kind == MixKind.Daylist) 2 * HourMs else 6 * HourMs
        if (!refresh) cache[key]?.let { (at, mix) -> if (System.currentTimeMillis() - at < ttl) return@withLock mix }
        val made = runCatching {
            when (kind) {
                MixKind.Familiar -> familiar()
                MixKind.Discoveries -> discoveries()
                MixKind.SuperMix -> superMix()
                MixKind.Daylist -> daylist(refresh)
                MixKind.Romance -> moodMix(listOf("romance", "romantic", "love"), MixKind.Romance)
                MixKind.Calm -> moodMix(listOf("chill", "relax", "calm", "sleep"), MixKind.Calm)
                MixKind.Mood -> mood?.let { moodMix(listOf(it.lowercase()), MixKind.Mood) }
            }
        }.onFailure { Timber.tag(Tag).w(it, "couldn't make %s", kind) }.getOrNull()
        cache[key] = System.currentTimeMillis() to made
        made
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
        val taste = intel.taste()
        val ranked = if (intel.enabled) {
            Intelligence.rerank(songs.map { intel.signalOf(it) }, SessionState(anchors = emptyList()), taste, Continuity.Discover, 0.8f)
                .sortedByDescending { s -> s.track.artistKeys.maxOfOrNull { taste.artistAffinity[it] ?: 0f } ?: 0f }
                .map { it.track }
        } else {
            songs.map { intel.signalOf(it) }.filter { it.id !in taste.dislikedSongs }
        }
        val byId = songs.associateBy { it.mediaId }
        val picked = Intelligence.capArtists(ranked, 2).mapNotNull { byId[it.id] }.take(30)
        if (picked.size < 6) return@withContext null
        val title = when (kind) {
            MixKind.Romance -> text(MixKind.Romance)
            MixKind.Calm -> text(MixKind.Calm)
            else -> category.title
        }
        ReplayMix(kind, title, textMoodSubtitle(category.title), picked, artworkOf(picked), moodTitle = category.title)
    }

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
            MixKind.Daylist, MixKind.Mood -> com.mochyy.mochymusic.R.string.etc_mix_daylist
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
        const val HourMs = 3_600_000L
        const val DayMs = 86_400_000L
    }
}

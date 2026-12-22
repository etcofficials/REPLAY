// ReplayHome.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.home

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import com.mochyy.mochymusic.ui.component.navigateToTab
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.intel.MixKind
import com.mochyy.mochymusic.etc.intel.MoodsRoute
import com.mochyy.mochymusic.etc.intel.ReplayMix
import com.mochyy.mochymusic.etc.intel.ReplayMixes
import com.mochyy.mochymusic.etc.intel.Suggestion
import com.mochyy.mochymusic.etc.intel.mixRoute
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.theme.ArtworkPalette
import com.mochyy.mochymusic.utils.rememberPreference
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import javax.inject.Inject

@Immutable
data class HomeCounts(val liked: Int = 0, val playlists: Int = 0, val albums: Int = 0, val artists: Int = 0, val downloads: Int = 0)

@Immutable
data class HomePlaylist(val id: String, val name: String, val songs: Int, val artwork: String?)

/** a catalogue shelf from the catalogue's own home feed, shown as it comes: its title, and its albums and playlists */
@Immutable
data class HomeShelf(val title: String, val albums: List<AlbumItem>, val playlists: List<PlaylistItem>)

/** why a section couldn't load, so the page says the real reason instead of always blaming the connection */
enum class LoadProblem {
    /** no network, or the catalogue couldn't be reached */
    Offline,
    /** the music source answered with an error */
    SourceError,
    /** the music source answered, with nothing to show */
    Empty,
}

/** a section that loads on its own: still loading, failed (with why, and a way to try again), or here */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val why: LoadProblem = LoadProblem.SourceError) : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

/** what a catalogue fetch came back with: the items, or why there are none */
sealed interface Fetched<out T> {
    data class Ok<T>(val value: T) : Fetched<T>
    data class Problem(val why: LoadProblem) : Fetched<Nothing>
}

/**
 * The home's data. Every section loads on its own, in the order it appears, so the top of the page is ready first and a
 * slow catalogue call never holds the rest back. Everything is real: the library on this phone, REPLAY Intelligence's
 * mixes and suggestions (ReplayMixes), and the catalogue's own new releases and shelves. The catalogue feed is read once
 * and shared (CatalogCache), and the view model outlives a trip to another screen, so coming back doesn't load again.
 */
@HiltViewModel
class ReplayHomeViewModel @Inject constructor(
    private val database: MusicDatabase,
    private val mixes: ReplayMixes,
    private val syncUtils: com.mochyy.mochymusic.utils.SyncUtils,
) : ViewModel() {
    /** the liked songs' ids, so a card's heart follows likes made anywhere; a like changes only that heart */
    val likedIds: StateFlow<Set<String>> = database.likedSongIdsSince(0L)
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** likes or unlikes a song from a card, the same way the song menu does (the song joins the library first) */
    fun toggleLike(item: MediaItem) {
        val metadata = item.metadata ?: return
        viewModelScope.launch(Dispatchers.IO) {
            database.transaction {
                val existing = getSongByIdBlocking(metadata.id)
                val song = if (existing == null) {
                    insert(metadata, com.mochyy.mochymusic.db.entities.SongEntity::toggleLike)
                    metadata.toSongEntity().toggleLike()
                } else {
                    existing.song.toggleLike().also { update(it) }
                }
                syncUtils.likeSong(song)
            }
        }
    }

    private val _counts = MutableStateFlow(HomeCounts())
    val counts: StateFlow<HomeCounts> = _counts.asStateFlow()
    private val _recent = MutableStateFlow<Load<List<MediaItem>>>(Load.Loading)
    val recent: StateFlow<Load<List<MediaItem>>> = _recent.asStateFlow()
    private val _suggestions = MutableStateFlow<Load<List<Suggestion>>>(Load.Loading)
    val suggestions: StateFlow<Load<List<Suggestion>>> = _suggestions.asStateFlow()
    private val _newReleases = MutableStateFlow<Load<List<AlbumItem>>>(Load.Loading)
    val newReleases: StateFlow<Load<List<AlbumItem>>> = _newReleases.asStateFlow()
    /** trending catalogue songs, only when New Releases has none to show (and labelled so) */
    // what is trending in the catalogue now (its own trending/top charts, read once for three hours), for a row of its own
    private val _trending = MutableStateFlow<List<MediaItem>>(emptyList())
    val trending: StateFlow<List<MediaItem>> = _trending.asStateFlow()
    private val _releasesInstead = MutableStateFlow<List<MediaItem>>(emptyList())
    val releasesInstead: StateFlow<List<MediaItem>> = _releasesInstead.asStateFlow()
    private val _madeForYou = MutableStateFlow<List<ReplayMix>>(emptyList())
    val madeForYou: StateFlow<List<ReplayMix>> = _madeForYou.asStateFlow()
    private val _shelves = MutableStateFlow<List<HomeShelf>>(emptyList())
    val shelves: StateFlow<List<HomeShelf>> = _shelves.asStateFlow()
    private val _playlists = MutableStateFlow<List<HomePlaylist>>(emptyList())
    val playlists: StateFlow<List<HomePlaylist>> = _playlists.asStateFlow()
    private val _newListener = MutableStateFlow(false)
    val newListener: StateFlow<Boolean> = _newListener.asStateFlow()

    // Recently Played, the shortcut counts and Your Playlists follow the library: they used to be read once when Home
    // was first made, so songs played afterwards never showed up until REPLAY restarted. Now a change to the tables
    // they come from reloads them, a second after the last change (a burst of plays is one reload).
    private val libraryChanged = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    private val libraryObserver = object : androidx.room.InvalidationTracker.Observer(arrayOf("event", "song", "playlist", "playlist_song_map", "album", "artist")) {
        override fun onInvalidated(tables: Set<String>) {
            libraryChanged.tryEmit(Unit)
        }
    }

    init {
        load()
        runCatching { database.invalidationTracker.addObserver(libraryObserver) }
        viewModelScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            libraryChanged.debounce(1_000).collect { runCatching { loadLibrary() } }
        }
    }

    override fun onCleared() {
        runCatching { database.invalidationTracker.removeObserver(libraryObserver) }
        super.onCleared()
    }

    fun load() {
        viewModelScope.launch { loadLibrary() }
        // REPLAY 2.0: Home's songs come from the shared recommendation engine (today's mixes, Gems, Discover); the old
        // suggestion, trending, Made for You and catalogue-shelf loads aren't shown any more, so they don't run
        viewModelScope.launch { delay(1_500); loadNewReleases() }
        viewModelScope.launch { delay(4_000); runCatching { loadShelves() } }
    }

    fun retrySuggestions() = viewModelScope.launch { loadSuggestions(refresh = true) }
    fun retryNewReleases() = viewModelScope.launch { loadNewReleases(refresh = true) }

    private suspend fun loadSuggestions(refresh: Boolean = false) {
        _suggestions.value = Load.Loading
        _suggestions.value = when (val got = mixes.suggestionsResult(refresh)) {
            is Fetched.Ok -> Load.Ready(got.value)
            is Fetched.Problem -> Load.Failed(got.why)
        }
    }

    private var releasesAutoRetried = false

    private suspend fun loadNewReleases(refresh: Boolean = false) {
        // keep what is on screen while a refresh runs; the skeleton is only for the very first load
        if (_newReleases.value !is Load.Ready) _newReleases.value = Load.Loading
        if (refresh) releasesAutoRetried = false
        _newReleases.value = when (val got = CatalogCache.newReleasesResult(refresh)) {
            is Fetched.Ok -> Load.Ready(got.value.take(16))
            is Fetched.Problem -> Load.Failed(got.why)
        }
        _releasesInstead.value = if (_newReleases.value is Load.Failed && (_newReleases.value as Load.Failed).why != LoadProblem.Offline) {
            CatalogCache.trendingSongs(refresh).map { it.toMediaItem() }
        } else {
            emptyList()
        }
        // a source that fails for a moment usually recovers: one more try after half a minute, once, never a loop
        val failed = _newReleases.value as? Load.Failed
        if (failed != null && failed.why == LoadProblem.SourceError && !releasesAutoRetried) {
            releasesAutoRetried = true
            delay(30_000L)
            if (_newReleases.value is Load.Failed) loadNewReleases(refresh = false)
        }
    }

    // the catalogue's own shelves of albums and playlists, beyond the songs used for suggestions
    private suspend fun loadShelves() {
        val home = CatalogCache.home() ?: return
        _shelves.value = buildShelves(home.sections)
    }

    private suspend fun loadLibrary() = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        fun count(sql: String) = runCatching { db.query(sql).use { if (it.moveToFirst()) it.getInt(0) else 0 } }.getOrDefault(0)
        _counts.value = HomeCounts(
            liked = count("SELECT COUNT(*) FROM song WHERE liked = 1"),
            playlists = count("SELECT COUNT(*) FROM playlist"),
            albums = count("SELECT COUNT(*) FROM album WHERE bookmarkedAt IS NOT NULL"),
            artists = count("SELECT COUNT(*) FROM artist WHERE bookmarkedAt IS NOT NULL"),
            downloads = count("SELECT COUNT(*) FROM song WHERE isDownloaded = 1"),
        )
        val recentIds = db.query("SELECT songId FROM event GROUP BY songId ORDER BY MAX(timestamp) DESC LIMIT 16").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        _recent.value = Load.Ready(songs(recentIds))
        _playlists.value = db.query(
            "SELECT p.id, p.name, (SELECT COUNT(*) FROM playlist_song_map m WHERE m.playlistId = p.id), " +
                "(SELECT s.thumbnailUrl FROM playlist_song_map m JOIN song s ON s.id = m.songId WHERE m.playlistId = p.id ORDER BY m.position LIMIT 1) " +
                "FROM playlist p ORDER BY p.lastUpdateTime DESC LIMIT 12",
        ).use { c -> buildList { while (c.moveToNext()) add(HomePlaylist(c.getString(0), c.getString(1) ?: "", c.getInt(2), c.getString(3))) } }
    }

    private suspend fun songs(ids: List<String>): List<MediaItem> {
        if (ids.isEmpty()) return emptyList()
        val byId = database.getSongsByIds(ids).associateBy { it.id }
        return ids.mapNotNull { byId[it]?.toMediaItem() }
    }
}

/**
 * The catalogue's home feed and new releases, read once and shared for a while (30 minutes and 6 hours), so the home
 * and REPLAY Intelligence never ask the catalogue twice for the same thing.
 */
object CatalogCache {
    private var home: Pair<Long, com.mochyy.mochymusic.module.catalog.HomePage>? = null
    private var releases: Pair<Long, List<AlbumItem>>? = null

    suspend fun home(refresh: Boolean = false): com.mochyy.mochymusic.module.catalog.HomePage? = withContext(Dispatchers.IO) {
        if (!refresh) home?.let { (at, page) -> if (System.currentTimeMillis() - at < 30 * 60_000L) return@withContext page }
        CatalogBackend.home().getOrNull()?.also { home = System.currentTimeMillis() to it }
    }

    @Volatile private var trending: Pair<Long, List<com.mochyy.mochymusic.module.catalog.SongItem>>? = null

    /**
     * What's trending in the catalogue right now (its trending, else top, songs chart), shown in place of New Releases
     * only when the catalogue has no new releases, and labelled as trending: old songs are never passed off as new.
     */
    suspend fun trendingSongs(refresh: Boolean = false): List<com.mochyy.mochymusic.module.catalog.SongItem> = withContext(Dispatchers.IO) {
        if (!refresh) trending?.let { (at, list) -> if (System.currentTimeMillis() - at < 3 * 3_600_000L) return@withContext list }
        val sections = CatalogBackend.getChartsPage().getOrNull()?.sections.orEmpty()
        val songs = (sections.filter { it.chartType == com.mochyy.mochymusic.module.catalog.ChartsPage.ChartType.TRENDING } +
            sections.filter { it.chartType == com.mochyy.mochymusic.module.catalog.ChartsPage.ChartType.TOP })
            .flatMap { it.items.filterIsInstance<com.mochyy.mochymusic.module.catalog.SongItem>() }
            .distinctBy { it.id }
            .take(16)
        if (songs.isNotEmpty()) trending = System.currentTimeMillis() to songs
        songs
    }

    suspend fun newReleases(refresh: Boolean = false): List<AlbumItem>? =
        (newReleasesResult(refresh) as? Fetched.Ok)?.value

    /**
     * New releases from the catalogue, from the first of its own sources that has them: its new-albums list, then its
     * Explore page's new releases, then any new-release shelf on its home feed. All real catalogue data; nothing made
     * up. When none has any, the reason is the real one: no connection (an I/O failure), an error from the music
     * source, or a source that simply returned nothing. Each failure is logged with its type.
     */
    suspend fun newReleasesResult(refresh: Boolean = false): Fetched<List<AlbumItem>> = withContext(Dispatchers.IO) {
        if (!refresh) releases?.let { (at, list) -> if (System.currentTimeMillis() - at < 6 * 3_600_000L) return@withContext Fetched.Ok(list) }
        var got = releaseSources(refresh)
        // REPLAY: accounts signed in to the music source browse it as themselves, and for some (typically older accounts
        // carried over with a saved sign-in) the new-releases pages come back empty or unreadable while Home still fills.
        // New releases aren't personal, so once, the same sources are asked as a guest; offline isn't retried
        if (got is Fetched.Problem && got.why != LoadProblem.Offline && CatalogBackend.useLoginForBrowse && !CatalogBackend.cookie.isNullOrBlank()) {
            val guest = guestBrowse { releaseSources(refresh, includeHome = false) }
            if (guest is Fetched.Ok) got = guest
            else timber.log.Timber.tag("CatalogCache").w("new releases: none as a guest either (%s)", (guest as Fetched.Problem).why)
        }
        if (got is Fetched.Ok) releases = System.currentTimeMillis() to got.value
        else timber.log.Timber.tag("CatalogCache").w("new releases: none from any source (%s)", (got as Fetched.Problem).why)
        // a source that is down for a moment must not blank a section that loaded earlier: the last good list (however
        // old, still real catalogue data) stays until a fresh one arrives
        if (got is Fetched.Problem && got.why != LoadProblem.Empty) releases?.let { (_, list) -> return@withContext Fetched.Ok(list) }
        got
    }

    private val guestLock = kotlinx.coroutines.sync.Mutex()

    /** runs [block] with signed-in browsing switched off, and always switches it back (one at a time) */
    private suspend fun <T> guestBrowse(block: suspend () -> T): T = guestLock.withLock {
        val was = CatalogBackend.useLoginForBrowse
        CatalogBackend.useLoginForBrowse = false
        try { block() } finally { CatalogBackend.useLoginForBrowse = was }
    }

    // [includeHome] false leaves out the home feed (a guest read must never replace the person's own cached home)
    private suspend fun releaseSources(refresh: Boolean, includeHome: Boolean = true): Fetched<List<AlbumItem>> {
        return firstReleases(
            listOfNotNull(
                { CatalogBackend.newReleaseAlbums() },
                { CatalogBackend.explore().map { it.newReleaseAlbums } },
                // the catalogue's new-releases page itself, read by its general page reader
                { CatalogBackend.browse(NewReleasesBrowseId).map { page -> page.items.flatMap { it.items }.filterIsInstance<AlbumItem>() } },
                // the new-releases chart, where the catalogue has one
                {
                    CatalogBackend.getChartsPage().map { charts ->
                        charts.sections.filter { it.chartType == com.mochyy.mochymusic.module.catalog.ChartsPage.ChartType.NEW_RELEASES }
                            .flatMap { it.items.filterIsInstance<AlbumItem>() }
                    }
                },
                if (!includeHome) null else suspend {
                    runCatching {
                        home(refresh)?.sections.orEmpty()
                            .filter { section -> section.title.lowercase().let { "release" in it || "new album" in it || "new music" in it } }
                            .flatMap { it.items.filterIsInstance<AlbumItem>() }
                    }
                },
            ),
            onError = { timber.log.Timber.tag("CatalogCache").w(it, "a new-releases source failed") },
        )
    }
}

private val Page: Color @Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.background
private val CardBg: Color @Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.card
private val Ink: Color @Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.ink
private val InkSoft: Color @Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.inkSoft
private val Hairline: Color @Composable get() = Ink.copy(alpha = 0.07f)

/** a mood on the home: its name, the words REPLAY Intelligence makes its mix from, an icon and its colour */
private data class MoodChip(val label: Int, val query: String?, val icon: Int, val color: Color)

private val Moods = listOf(
    MoodChip(R.string.etc_mood_chill, "Chill", R.drawable.bedtime, Color(0xFF7C9CFF)),
    MoodChip(R.string.etc_mood_focus, "Focus", R.drawable.lyrics, Color(0xFF4FC3A1)),
    MoodChip(R.string.etc_mood_workout, "Workout", R.drawable.speed, Color(0xFFFF7A59)),
    MoodChip(R.string.etc_mood_romance, "Romance", R.drawable.favorite, Color(0xFFFF6F91)),
    MoodChip(R.string.etc_mood_happy, "Feel good", R.drawable.star, Color(0xFFFFC857)),
    MoodChip(R.string.etc_mood_sad, "Sad", R.drawable.music_note, Color(0xFF8C9BB8)),
    MoodChip(R.string.etc_mood_energetic, "Energy booster", R.drawable.trending_up, Color(0xFFFF9F43)),
    MoodChip(R.string.etc_mood_dark, "Dark", R.drawable.equalizer, Color(0xFF9A86D6)),
    MoodChip(R.string.etc_mood_nostalgic, "Nostalgic", R.drawable.history, Color(0xFFD9A86C)),
    MoodChip(R.string.etc_mood_relaxed, "Relax", R.drawable.all_inclusive, Color(0xFF64B6AC)),
    MoodChip(R.string.etc_mood_party, "Party", R.drawable.graphic_eq, Color(0xFFE77BF0)),
    MoodChip(R.string.etc_mood_driving, "Commute", R.drawable.radio, Color(0xFF5AB0FF)),
    MoodChip(R.string.etc_mood_more, null, R.drawable.more_horiz, Color(0xFFB8B0A8)),
)

/** a card in Your Mixes or AI Playlists: what opens when it's tapped */
private data class MixEntry(val title: Int, val subtitle: Int, val icon: Int, val kind: MixKind, val query: String? = null)

/** the catalogue-made mixes in Your Mixes; Mix 1, Mix 2 and the Daily Mix are added when there's history for them */
private val StarterMixes = listOf(
    MixEntry(R.string.etc_mixes_romantic, R.string.etc_mixes_romantic_sub, R.drawable.favorite, MixKind.Romance),
    MixEntry(R.string.etc_mixes_chill, R.string.etc_mixes_chill_sub, R.drawable.bedtime, MixKind.Calm),
    MixEntry(R.string.etc_mixes_focus, R.string.etc_mixes_focus_sub, R.drawable.lyrics, MixKind.Query, "Focus"),
    MixEntry(R.string.etc_mixes_workout, R.string.etc_mixes_workout_sub, R.drawable.speed, MixKind.Query, "Workout"),
    MixEntry(R.string.etc_mixes_late, R.string.etc_mixes_late_sub, R.drawable.bedtime, MixKind.Query, "Late night"),
    MixEntry(R.string.etc_mixes_weekend, R.string.etc_mixes_weekend_sub, R.drawable.graphic_eq, MixKind.Query, "Weekend"),
)

private fun aiPlaylists(hour: Int) = listOf(
    MixEntry(R.string.etc_ai_discover, R.string.etc_ai_discover_sub, R.drawable.star, MixKind.Query, "New music"),
    MixEntry(R.string.etc_ai_punjabi, R.string.etc_ai_punjabi_sub, R.drawable.mic, MixKind.Query, "Punjabi"),
    MixEntry(R.string.etc_ai_phonk, R.string.etc_ai_phonk_sub, R.drawable.trending_up, MixKind.Query, "Phonk"),
    MixEntry(R.string.etc_ai_lofi, R.string.etc_ai_lofi_sub, R.drawable.bedtime, MixKind.Query, "Lo-fi"),
    // the mood for the time of day it is, said plainly in its subtitle
    MixEntry(
        R.string.etc_ai_mood, R.string.etc_ai_mood_sub, R.drawable.music_note, MixKind.Query,
        when (hour) { in 5..11 -> "Feel good"; in 12..16 -> "Focus"; in 17..21 -> "Chill"; else -> "Sleep" },
    ),
    MixEntry(R.string.etc_ai_focus, R.string.etc_ai_focus_sub, R.drawable.lyrics, MixKind.Query, "Focus"),
    MixEntry(R.string.etc_ai_workout, R.string.etc_ai_workout_sub, R.drawable.speed, MixKind.Query, "Workout"),
    MixEntry(R.string.etc_ai_romantic, R.string.etc_ai_romantic_sub, R.drawable.favorite, MixKind.Query, "Romance"),
)

/**
 * REPLAY's home, discovery first. In order: the wordmark and greeting, search, the shortcuts, Suggested for You (real
 * song suggestions with their reasons, from the first session on), Recently Played, New Releases (the catalogue's),
 * Made for You (REPLAY Intelligence's mixes from this phone's listening, or the catalogue's own playlists for someone
 * new), Your Mixes, AI Playlists (made on the spot from the catalogue, ranked to taste), Browse by Mood, Your
 * Playlists, Blend, and more from the catalogue.
 *
 * Look: the dark REPLAY page lit softly from the top by the playing song's colour (blended into REPLAY's peach, 400 ms),
 * artwork in front, warm accents. Motion: sections rise in once as they first appear, artwork crossfades in, cards press
 * in under the finger, play turns to pause on the card that's playing. Motion follows ReplayMotion (Battery Saver, heat,
 * Android's animation setting); nothing loops, so nothing runs while the page is still.
 */
@Composable
fun ReplayHome(navController: NavController, viewModel: ReplayHomeViewModel = hiltViewModel()) {
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val releasesInstead by viewModel.releasesInstead.collectAsStateWithLifecycle()
    val trending by viewModel.trending.collectAsStateWithLifecycle()
    val newReleases by viewModel.newReleases.collectAsStateWithLifecycle()
    val madeForYou by viewModel.madeForYou.collectAsStateWithLifecycle()
    val shelves by viewModel.shelves.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val newListener by viewModel.newListener.collectAsStateWithLifecycle()
    val (username) = rememberPreference(UsernameKey, "")
    val (picture) = rememberPreference(ProfilePicUriKey, "")
    val connection = LocalPlayerConnection.current
    val playingId = connection?.mediaMetadata?.collectAsStateWithLifecycle()?.value?.id
    val isPlaying = connection?.isPlaying?.collectAsStateWithLifecycle()?.value == true
    val motion = rememberMotionLevel()
    val seed = LocalArtworkColor.current
    // REPLAY peach nudged a third of the way toward the playing song's own colour
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val accent by animateColorAsState(lerp(theme.accent, ArtworkPalette.from(seed).accent, 0.35f), tween(3_500), label = "homeAccent")
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val hour = remember { LocalTime.now().hour }
    // sections rise in once, the first time they're shown; scrolling back never replays it
    val revealed = rememberSaveable { mutableStateOf(setOf<String>()) }
    var customOpen by remember { mutableStateOf(false) }
    // the "New playlist" card opens the existing creator sheet (name, description, cover) and then the new playlist
    var createPlaylistOpen by remember { mutableStateOf(false) }
    if (createPlaylistOpen) {
        com.mochyy.mochymusic.ui.component.CreatePlaylistDialog(
            onDismiss = { createPlaylistOpen = false },
            onPlaylistCreated = { id -> createPlaylistOpen = false; navController.navigate("local_playlist/$id") },
        )
    }
    val listState = rememberLazyListState()
    val liked by viewModel.likedIds.collectAsStateWithLifecycle()
    // REPLAY 2.0: today's mixes, Forgotten Gems and Discover (made once a day in the background, kept on the phone)
    val mixBook: com.mochyy.mochymusic.etc.intel.MixBookViewModel = hiltViewModel()
    val bookMixes by mixBook.mixes.collectAsStateWithLifecycle()
    var gems by remember { mutableStateOf<List<com.etclabs.replay.intel.Gem>>(emptyList()) }
    var discover by remember { mutableStateOf<List<com.etclabs.replay.intel.Track>>(emptyList()) }
    LaunchedEffect(Unit) {
        mixBook.load()
        gems = runCatching { mixBook.book.gems() }.getOrDefault(emptyList())
        discover = runCatching { mixBook.book.discover() }.getOrDefault(emptyList())
    }
    // the opening: atmosphere, wordmark, avatar, greeting, search, the shortcuts one by one, then Suggested for You;
    // played once per visit (not again on coming back from a playlist), skipped under minimal motion
    var entered by rememberSaveable { mutableStateOf(false) }
    val opening = remember { Animatable(if (entered || motion == MotionLevel.Minimal) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (opening.value < 1f) opening.animateTo(1f, tween(if (motion == MotionLevel.Full) 1_300 else 700, easing = FastOutSlowInEasing))
        entered = true
    }
    val secondary = remember(seed) { ArtworkPalette.from(seed).container }

    // REPLAY 2.0, two ways to play: one song picked starts that song's own radio (its language, its sound, the listener's
    // taste), never the next card on Home; a section's Play button plays that whole section in its order
    val playOne: (MediaItem) -> Unit = { item ->
        if (item.mediaId == playingId) connection?.togglePlayPause() else connection?.playSongRadio(item)
    }
    val playAll: (List<MediaItem>, String) -> Unit = { items, title ->
        if (items.isNotEmpty()) connection?.playQueue(ListQueue(title = title, items = items, startIndex = 0))
    }
    val openMix: (MixKind, String?) -> Unit = { kind, query -> navController.navigate(mixRoute(kind, query)) }

    Box(Modifier.fillMaxSize().background(Page)) {
        // the living atmosphere behind everything: soft pools of the song's colours drifting very slowly
        HomeAurora(Modifier.fillMaxSize().graphicsLayer { alpha = homeStage(opening.value, 0f) })
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottom + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // 1. branding, greeting, lit from the top by the playing song's colour (it scrolls away with the header)
            item("header", contentType = "header") {
                Box(Modifier.fillMaxWidth()) {
                // REPLAY 2.0: the living blossom scene, in the playing song's colours; it scrolls away with the header
                BlossomScene(SceneKind.Home, fadeTo = Page, modifier = Modifier.matchParentSize().graphicsLayer { alpha = homeStage(opening.value, 0f) })
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = top + 10.dp, bottom = 26.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        Column(Modifier.weight(1f).homeStaged(opening, 1f)) {
                            ReplayWordmark(Modifier.height(22.dp).revealWipe(opening, 1f).logoLightSweep(), lit = accent)
                            val songTheme = com.mochyy.mochymusic.etc.theme.LocalSongTheme.current
                            Text(
                                stringResource(R.string.etc_by_etc_labs), color = InkSoft, fontSize = 10.sp, letterSpacing = 3.sp,
                                modifier = Modifier
                                    .padding(top = 5.dp)
                                    .revealWipe(opening, 1.8f)
                                    // its light follows the wordmark's a moment later, the same burst, nothing in between
                                    .lightSweep(intervalMs = 7_000L, sweepMs = 1_300L, offsetMs = 900L, strength = 0.6f)
                                    .drawBehind {
                                        // a soft light under the unchanged lettering
                                        drawRect(Brush.horizontalGradient(listOf(songTheme.value.primary.copy(alpha = 0.16f), Color.Transparent)), topLeft = Offset(-8.dp.toPx(), size.height * 0.1f), size = androidx.compose.ui.geometry.Size(size.width + 40.dp.toPx(), size.height * 0.9f))
                                    },
                            )
                        }
                        Box(
                            Modifier
                                .homeStaged(opening, 2f, scaleFrom = 0.8f)
                                .size(48.dp)
                                .drawBehind { drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent)), radius = size.minDimension * 0.75f) }
                                .songRing(2.dp),
                        ) {
                            AsyncImage(
                                model = picture.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" },
                                contentDescription = stringResource(R.string.etc_home_profile),
                                contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.person),
                                error = painterResource(R.drawable.person),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .clickable { navController.navigate(com.mochyy.mochymusic.etc.profile.ReplayProfileRoute) },
                            )
                        }
                    }
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 16.dp).homeStaged(opening, 3f)) {
                        // the greeting changes with the time of day by crossfading; the name crossfades when it's edited
                        AnimatedContent(greetingFor(hour), transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(250)) }, label = "greeting") { res ->
                            Text(stringResource(res), color = InkSoft, fontSize = 20.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AnimatedContent(username, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(250)) }, label = "name", modifier = Modifier.weight(1f, fill = false)) { name ->
                                Text(
                                    name.ifBlank { stringResource(R.string.etc_home_listener) },
                                    color = Ink, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.revealWipe(opening, 3.3f).lightSweep(intervalMs = 9_000L, sweepMs = 1_800L, offsetMs = 3_500L, strength = 0.5f),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            // the little sound mark rises once with the greeting, then rests
                            SoundMark(accent, opening)
                        }
                        Text(
                            stringResource(R.string.etc_about_tagline_short), color = InkSoft, fontSize = 15.sp,
                            modifier = Modifier.lightSweep(intervalMs = 12_000L, sweepMs = 1_600L, offsetMs = 6_000L, strength = 0.35f),
                        )
                    }
                }
                }
            }

            // 2. search
            item("search", contentType = "search") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .homeStaged(opening, 4f, scaleFrom = 0.96f)
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .height(54.dp)
                        .songEdge(radius = 27.dp, width = 1.3.dp, glow = 1f, drift = true)
                        .clip(RoundedCornerShape(50))
                        .background(Ink.copy(alpha = 0.06f))
                        .clickable { navController.navigateToTab(Screens.Search.route) }
                        .padding(horizontal = 18.dp),
                ) {
                    Image(painterResource(R.drawable.search_outline), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.etc_home_search), color = InkSoft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // 3. shortcuts
            item("tiles", contentType = "tiles") {
                // REPLAY 2.0: the four library shortcuts across the width (history and downloads stay in Library and Recently played)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    QuickTile(R.drawable.favorite_border, stringResource(R.string.etc_home_liked), counts.liked.toString(), accent, Modifier.weight(1f).homeStaged(opening, 5.0f)) { navController.navigate("auto_playlist/liked") }
                    QuickTile(R.drawable.queue_music, stringResource(R.string.etc_home_playlists), counts.playlists.toString(), accent, Modifier.weight(1f).homeStaged(opening, 5.4f)) { navController.navigate("library/playlists") }
                    QuickTile(R.drawable.album, stringResource(R.string.etc_home_albums), counts.albums.toString(), accent, Modifier.weight(1f).homeStaged(opening, 5.8f)) { navController.navigateToTab(Screens.Library.route) }
                    QuickTile(R.drawable.artist, stringResource(R.string.etc_home_artists), counts.artists.toString(), accent, Modifier.weight(1f).homeStaged(opening, 6.2f)) { navController.navigateToTab(Screens.Library.route) }
                }
            }

            // REPLAY in-app updates: a quiet card while one waits (never a full-screen prompt)
            item("update", contentType = "update") {
                com.mochyy.mochymusic.etc.update.UpdateAvailableCard { navController.navigate(com.mochyy.mochymusic.etc.update.UpdateRoute) }
                com.mochyy.mochymusic.etc.update.UpdatePrompt { navController.navigate(com.mochyy.mochymusic.etc.update.UpdateRoute) }
            }

            // REPLAY 2.0: Continue listening, the song REPLAY is on (playing, or where it stopped) with its real progress
            if (playingId != null) {
                item("continue_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_continue), accent, onSeeAll = { navController.navigate("history") }) }
                item("continue", contentType = "continue") { ContinueCard(accent, motion) }
            }

            // REPLAY 2.0: Browse by Mood as one row of chips, right under the shortcuts
            item("moods_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_moods), accent, onSeeAll = { navController.navigate(MoodsRoute) }) }
            item("moods", contentType = "mood_row") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(Moods, key = { "mood" + it.label }) { mood ->
                        MoodTile(stringResource(mood.label), mood.icon, mood.color) {
                            // REPLAY 2.0: a mood plays in the person's own languages and near their taste (MixEngine)
                            val personal = moodFor(mood.query)
                            when {
                                personal != null -> navController.navigate(com.mochyy.mochymusic.etc.intel.moodRoute(personal))
                                mood.query == null -> navController.navigate(MoodsRoute)
                                else -> openMix(MixKind.Query, mood.query)
                            }
                        }
                    }
                }
            }

            // 4. Suggested for You
            item("suggested_h", contentType = "header_row") {
                val title = stringResource(R.string.etc_home_suggested)
                val list = (suggestions as? Load.Ready)?.value.orEmpty().map { it.item }
                Box(Modifier.homeStaged(opening, 7.6f)) {
                    SectionHeader(title, accent, onPlay = if (list.isEmpty()) null else ({ playAll(list, title) }))
                }
            }
            item("suggested", contentType = "song_row") {
                Box(Modifier.homeStaged(opening, 8.2f)) {
                    when (val s = suggestions) {
                        Load.Loading -> SkeletonRow(CardWidth, CardWidth + 58.dp)
                        is Load.Failed -> RetryNote(stringResource(suggestProblemText(s.why)), accent, viewModel::retrySuggestions)
                        is Load.Ready -> {
                            val items = remember(s.value) { s.value.map { it.item } }
                            val rowState = rememberLazyListState()
                            val parallax = rememberParallax(rowState)
                            LazyRow(
                                state = rowState,
                                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(rowState),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(s.value, key = { _, it -> "s" + it.item.mediaId }) { i, suggestion ->
                                    val key = "s" + suggestion.item.mediaId
                                    SongCard(
                                        item = suggestion.item, reason = suggestion.reason, accent = accent, motion = motion,
                                        playing = suggestion.item.mediaId == playingId && isPlaying,
                                        current = suggestion.item.mediaId == playingId,
                                        liked = suggestion.item.mediaId in liked,
                                        onLike = { viewModel.toggleLike(suggestion.item) },
                                        parallax = { parallax(key) },
                                    ) { playOne(suggestion.item) }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Recently Played
            item("recent_h", contentType = "header_row") {
                val title = stringResource(R.string.etc_home_recent)
                val list = (recent as? Load.Ready)?.value.orEmpty()
                SectionHeader(title, accent, onSeeAll = { navController.navigate("history") }, onPlay = if (list.isEmpty()) null else ({ playAll(list, title) }))
            }
            item("recent", contentType = "song_row") {
                Reveal("recent", revealed, motion) {
                    when (val r = recent) {
                        Load.Loading, is Load.Failed -> SkeletonRow(CardWidth, CardWidth + 40.dp)
                        is Load.Ready -> if (r.value.isEmpty()) {
                            EmptyNote(stringResource(R.string.etc_home_recent_empty))
                        } else {
                            val rowState = rememberLazyListState()
                            val parallax = rememberParallax(rowState)
                            LazyRow(
                                state = rowState,
                                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(rowState),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(r.value, key = { _, it -> "r" + it.mediaId }) { i, item ->
                                    val key = "r" + item.mediaId
                                    SongCard(
                                        item = item, reason = null, accent = accent, motion = motion,
                                        playing = item.mediaId == playingId && isPlaying,
                                        current = item.mediaId == playingId,
                                        liked = item.mediaId in liked,
                                        onLike = { viewModel.toggleLike(item) },
                                        parallax = { parallax(key) },
                                    ) { playOne(item) }
                                }
                            }
                        }
                    }
                }
            }

            // 6. New Releases, from the catalogue: titles, artists and artwork as it gives them (a year only if it has one)
            item("releases_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_new_releases), accent, onSeeAll = { navController.navigate(NewReleasesRoute) }) }
            item("releases", contentType = "album_row") {
                Reveal("releases", revealed, motion) {
                    when (val n = newReleases) {
                        Load.Loading -> SkeletonRow(CardWidth, CardWidth + 40.dp)
                        is Load.Failed -> if (releasesInstead.isEmpty()) {
                            RetryNote(stringResource(problemText(n.why)), accent, viewModel::retryNewReleases)
                        } else {
                            Column {
                                // said plainly: these are trending songs, not new releases
                                Text(
                                    stringResource(R.string.etc_home_releases_instead),
                                    color = theme.inkSoft, fontSize = 13.sp,
                                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                                )
                                val rowState = rememberLazyListState()
                                val parallax = rememberParallax(rowState)
                                LazyRow(
                                    state = rowState,
                                    flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(rowState),
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    itemsIndexed(releasesInstead, key = { _, it -> "t" + it.mediaId }) { i, item ->
                                        val key = "t" + item.mediaId
                                        SongCard(
                                            item = item, reason = null, accent = accent, motion = motion,
                                            playing = item.mediaId == playingId && isPlaying,
                                            current = item.mediaId == playingId,
                                            liked = item.mediaId in liked,
                                            onLike = { viewModel.toggleLike(item) },
                                            parallax = { parallax(key) },
                                        ) { playOne(item) }
                                    }
                                }
                            }
                        }
                        is Load.Ready -> {
                            val rowState = rememberLazyListState()
                            val parallax = rememberParallax(rowState)
                            LazyRow(
                                state = rowState,
                                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(rowState),
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(n.value, key = { "n" + it.browseId }) { album ->
                                    CoverCard(
                                        artwork = album.thumbnail,
                                        title = album.title,
                                        subtitle = listOfNotNull(album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }, album.year?.toString()).joinToString(" · "),
                                        motion = motion,
                                        parallax = { parallax("n" + album.browseId) },
                                    ) { navController.navigate("album/${album.browseId}") }
                                }
                            }
                        }
                    }
                }
            }

            // 6b. Trending now: the catalogue's own charts, a row only when it has songs and New Releases isn't already showing them
            if (trending.isNotEmpty() && releasesInstead.isEmpty()) {
                item("trending_h", contentType = "header_row") {
                    val title = stringResource(R.string.etc_home_trending)
                    SectionHeader(title, accent, onPlay = { playAll(trending, title) })
                }
                item("trending", contentType = "album_row") {
                    Reveal("trending", revealed, motion) {
                        val rowState = rememberLazyListState()
                        val parallax = rememberParallax(rowState)
                        LazyRow(
                            state = rowState,
                            flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(rowState),
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(trending, key = { _, it -> "tr" + it.mediaId }) { i, item ->
                                val key = "tr" + item.mediaId
                                SongCard(
                                    item = item, reason = null, accent = accent, motion = motion,
                                    playing = item.mediaId == playingId && isPlaying,
                                    current = item.mediaId == playingId,
                                    liked = item.mediaId in liked,
                                    onLike = { viewModel.toggleLike(item) },
                                    parallax = { parallax(key) },
                                ) { playOne(item) }
                            }
                        }
                    }
                }
            }

            // 7. Made for You: REPLAY Intelligence's mixes from this phone's listening; someone new sees the catalogue's
            // own playlists instead, under the catalogue's shelf name
            // one playlist can sit on two shelves: each shows once (its key must be unique in the row)
            val catalogPlaylists = shelves.flatMap { shelf -> shelf.playlists.map { shelf.title to it } }.distinctBy { it.second.id }.take(8)
            if (madeForYou.isNotEmpty() || catalogPlaylists.isNotEmpty()) {
                item("mfy_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_made_for_you), accent) }
                item("mfy", contentType = "feature_row") {
                    Reveal("mfy", revealed, motion) {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(madeForYou, key = { "m" + it.kind.name }) { mix ->
                                FeatureCard(
                                    eyebrow = stringResource(madeForYouLabel(mix.kind)),
                                    title = mix.title, subtitle = mix.subtitle, artwork = mix.artwork, accent = accent, motion = motion,
                                    onPlay = { playAll(mix.songs, mix.title) },
                                ) { openMix(mix.kind, null) }
                            }
                            if (madeForYou.isEmpty()) {
                                items(catalogPlaylists, key = { "c" + it.second.id }) { (shelf, playlist) ->
                                    FeatureCard(
                                        eyebrow = shelf, title = playlist.title, subtitle = playlist.author?.name.orEmpty(),
                                        artwork = listOfNotNull(playlist.thumbnail), accent = accent, motion = motion, onPlay = null,
                                    ) { navController.navigate("online_playlist/${playlist.id}") }
                                }
                            }
                        }
                    }
                }
            }

            // 8. Your Mixes (REPLAY 2.0): Super Mix and eight mixes made each day by the shared MixEngine; All mixes opens them all
            item("mixes_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_your_mixes), accent, onSeeAll = { navController.navigate(com.mochyy.mochymusic.etc.intel.MixesRoute) }) }
            item("mixes", contentType = "mix_row") {
                Reveal("mixes", revealed, motion) {
                    when (val b = bookMixes) {
                        com.mochyy.mochymusic.etc.intel.Book.Loading -> SkeletonRow(150.dp, 150.dp)
                        com.mochyy.mochymusic.etc.intel.Book.Failed -> RetryNote(stringResource(R.string.etc_mixes_failed), accent) { mixBook.load(refresh = true) }
                        is com.mochyy.mochymusic.etc.intel.Book.Ready -> LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(b.value, key = { "bm" + it.plan.id }) { mix ->
                                MixTile(
                                    title = mix.plan.title, subtitle = stringResource(R.string.etc_mix_count_today, mix.tracks.size),
                                    artwork = mix.tracks.mapNotNull { it.artwork }.distinct().take(4),
                                    icon = R.drawable.music_note, starter = mix.plan.starter, accent = accent, motion = motion,
                                ) { navController.navigate(com.mochyy.mochymusic.etc.intel.mixRoute(mix.plan.id)) }
                            }
                        }
                    }
                }
            }

            // REPLAY 2.0: Forgotten Gems, songs this person loved and hasn't played in a while
            if (gems.isNotEmpty()) {
                item("gems_h", contentType = "header_row") {
                    val title = stringResource(R.string.etc_gems_title)
                    val list = remember(gems) { mixBook.book.mediaItems(gems.map { it.track }) }
                    SectionHeader(title, accent, onSeeAll = { navController.navigate(com.mochyy.mochymusic.etc.intel.GemsRoute) }, onPlay = { playAll(list, title) })
                }
                item("gems", contentType = "song_row") {
                    val list = remember(gems) { mixBook.book.mediaItems(gems.map { it.track }) }
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(gems.take(12), key = { _, g -> "g" + g.track.id }) { i, gem ->
                            val item = list[i]
                            SongCard(
                                item = item, reason = gem.line, accent = accent, motion = motion,
                                playing = item.mediaId == playingId && isPlaying, current = item.mediaId == playingId,
                                liked = item.mediaId in liked, onLike = { viewModel.toggleLike(item) },
                            ) { playOne(item) }
                        }
                    }
                }
            }

            // REPLAY 2.0: Discover, new songs and artists close to this person's taste
            if (discover.isNotEmpty()) {
                item("disc_h", contentType = "header_row") {
                    val title = stringResource(R.string.etc_discover_title)
                    val list = remember(discover) { mixBook.book.mediaItems(discover) }
                    SectionHeader(title, accent, onSeeAll = { navController.navigate(com.mochyy.mochymusic.etc.intel.DiscoverRoute) }, onPlay = { playAll(list, title) })
                }
                item("disc", contentType = "song_row") {
                    val list = remember(discover) { mixBook.book.mediaItems(discover) }
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(list.take(12), key = { _, it -> "d" + it.mediaId }) { _, item ->
                            SongCard(
                                item = item, reason = null, accent = accent, motion = motion,
                                playing = item.mediaId == playingId && isPlaying, current = item.mediaId == playingId,
                                liked = item.mediaId in liked, onLike = { viewModel.toggleLike(item) },
                            ) { playOne(item) }
                        }
                    }
                }
            }

            // 9. AI Playlists: each is made when it's opened, from the catalogue's real playlists, ranked to taste
            item("ai_h", contentType = "header_row") {
                SectionHeader(stringResource(R.string.etc_home_ai), accent, icon = R.drawable.star, note = stringResource(R.string.etc_home_ai_note))
            }
            item("ai", contentType = "ai_row") {
                Reveal("ai", revealed, motion) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(aiPlaylists(hour), key = { "a" + it.title }) { entry ->
                            AiPill(stringResource(entry.title), stringResource(entry.subtitle), entry.icon, accent) { openMix(entry.kind, entry.query) }
                        }
                        item("custom") {
                            AiPill(stringResource(R.string.etc_ai_custom), stringResource(R.string.etc_ai_custom_sub), R.drawable.edit, accent) { customOpen = true }
                        }
                    }
                }
            }

            // 11. Your Playlists
            item("pl_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_your_playlists), accent, onSeeAll = { navController.navigate("library/playlists") }) }
            item("pl", contentType = "playlist_row") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(playlists, key = { "l" + it.id }) { p ->
                        CoverCard(artwork = p.artwork, title = p.name, subtitle = stringResource(R.string.etc_home_songs, p.songs), motion = motion) {
                            navController.navigate("local_playlist/${p.id}")
                        }
                    }
                    item("new") {
                        val (source, scale) = pressScale()
                        Column(
                            Modifier
                                .width(CardWidth)
                                .graphicsLayer { scaleX = scale(); scaleY = scale() }
                                .clickable(interactionSource = source, indication = null) { createPlaylistOpen = true },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(CardWidth).clip(RoundedCornerShape(20.dp)).background(CardBg).border(1.dp, Hairline, RoundedCornerShape(20.dp))) {
                                Image(painterResource(R.drawable.add), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(32.dp))
                            }
                            Text(stringResource(R.string.etc_home_new_playlist), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                        }
                    }
                }
            }

            // 12. Blend
            item("blend", contentType = "blend") {
                Box(Modifier.padding(top = 18.dp)) {
                    com.mochyy.mochymusic.etc.blend.BlendEntryCard { navController.navigate(com.mochyy.mochymusic.etc.blend.BlendHomeRoute) }
                }
            }

            // 13. more from the catalogue: its own shelves of albums and playlists, under its own names
            shelves.forEachIndexed { index, shelf ->
                item("shelf_h$index", contentType = "header_row") { SectionHeader(shelf.title, accent) }
                item("shelf$index", contentType = "album_row") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(shelf.albums, key = { "sa" + it.browseId }) { album ->
                            CoverCard(album.thumbnail, album.title, album.artists?.joinToString { it.name }.orEmpty(), motion) { navController.navigate("album/${album.browseId}") }
                        }
                        items(shelf.playlists, key = { "sp" + it.id }) { playlist ->
                            CoverCard(playlist.thumbnail, playlist.title, playlist.author?.name.orEmpty(), motion) { navController.navigate("online_playlist/${playlist.id}") }
                        }
                    }
                }
            }
        }
    }

    if (customOpen) {
        CustomPlaylistDialog(onDismiss = { customOpen = false }) { words ->
            customOpen = false
            openMix(MixKind.Query, words)
        }
    }
}

private val CardWidth = 150.dp

/** the Home mood chip's catalogue word to REPLAY's personal mood collections; null for the ones that stay catalogue mixes */
private fun moodFor(query: String?): com.etclabs.replay.intel.Mood? = when (query) {
    "Chill" -> com.etclabs.replay.intel.Mood.Chill
    "Focus" -> com.etclabs.replay.intel.Mood.Focus
    "Workout", "Energy booster" -> com.etclabs.replay.intel.Mood.Energy
    "Romance" -> com.etclabs.replay.intel.Mood.Romantic
    "Feel good" -> com.etclabs.replay.intel.Mood.Happy
    "Sad" -> com.etclabs.replay.intel.Mood.Sad
    "Dark" -> com.etclabs.replay.intel.Mood.LateNight
    "Relax" -> com.etclabs.replay.intel.Mood.Relaxing
    "Party" -> com.etclabs.replay.intel.Mood.Party
    else -> null
}

/**
 * The catalogue's album and playlist shelves for the home: shelves with at least three of them, each album and
 * playlist once (the catalogue can repeat one, and a repeated key crashes a lazy row), at most twelve of each.
 */
internal fun buildShelves(sections: List<com.mochyy.mochymusic.module.catalog.HomePage.Section>): List<HomeShelf> =
    sections.mapNotNull { section ->
        val albums = section.items.filterIsInstance<AlbumItem>().distinctBy { it.browseId }
        val playlists = section.items.filterIsInstance<PlaylistItem>().distinctBy { it.id }
        if (albums.size + playlists.size < 3) null else HomeShelf(section.title, albums.take(12), playlists.take(12))
    }.take(3)

/**
 * The first real list of new releases among [sources] (tried in order), each album once; or, when none has any,
 * why: an I/O failure means no connection, another error means the music source failed, nothing at all means empty.
 */
internal suspend fun firstReleases(sources: List<suspend () -> Result<List<AlbumItem>>>, onError: (Throwable) -> Unit = {}): Fetched<List<AlbumItem>> {
    val errors = mutableListOf<Throwable>()
    for (source in sources) {
        val result = source()
        result.exceptionOrNull()?.let { errors += it; onError(it) }
        val list = result.getOrNull().orEmpty().distinctBy { it.browseId }
        if (list.isNotEmpty()) return Fetched.Ok(list)
    }
    return Fetched.Problem(problemOf(errors))
}

/** why nothing came back: an I/O failure means no connection, another error the music source, no error at all empty */
internal fun problemOf(errors: List<Throwable>): LoadProblem = when {
    errors.any { it is java.io.IOException && it !is com.mochyy.mochymusic.backend.NoBackendInstalledException && it !is com.mochyy.mochymusic.backend.NoPackAnswerException } -> LoadProblem.Offline
    errors.isNotEmpty() -> LoadProblem.SourceError
    else -> LoadProblem.Empty
}

/** the catalogue's own new-releases page */
private const val NewReleasesBrowseId = "FEmusic_new_releases_albums"

/** what to say when Suggested for You can't be shown, by the real reason */
internal fun suggestProblemText(why: LoadProblem): Int = when (why) {
    LoadProblem.Offline -> R.string.etc_home_suggest_offline
    LoadProblem.SourceError -> R.string.etc_home_suggest_source
    LoadProblem.Empty -> R.string.etc_home_suggest_empty
}

/** what to say when New Releases can't be shown, by the real reason */
internal fun problemText(why: LoadProblem): Int = when (why) {
    LoadProblem.Offline -> R.string.etc_home_releases_offline
    LoadProblem.SourceError -> R.string.etc_home_releases_source
    LoadProblem.Empty -> R.string.etc_home_releases_empty
}

private fun greetingFor(hour: Int): Int = when (hour) {
    in 5..11 -> R.string.etc_home_morning
    in 12..16 -> R.string.etc_home_afternoon
    in 17..21 -> R.string.etc_home_evening
    else -> R.string.etc_home_night
}

private fun madeForYouLabel(kind: MixKind): Int = when (kind) {
    MixKind.SuperMix -> R.string.etc_home_mfy_recommended
    MixKind.Familiar -> R.string.etc_home_mfy_listening
    MixKind.Discoveries -> R.string.etc_home_mfy_discover
    else -> R.string.etc_home_mfy_daily
}

private fun yourMixTitle(kind: MixKind): Int = when (kind) {
    MixKind.Familiar -> R.string.etc_mixes_mix1
    MixKind.Discoveries -> R.string.etc_mixes_mix2
    else -> R.string.etc_mixes_daily
}

// ---- motion -------------------------------------------------------------------------------------------

/** how far an element at [index] in the opening is through its entrance, given the opening's progress */
private fun homeStage(p: Float, index: Float, length: Float = 0.32f): Float = ((p - index * 0.075f) / length).coerceIn(0f, 1f)

/**
 * Draws an element in from left to right at its turn in the opening, like ink being written: only a clip on what is
 * already drawn (the lettering itself is untouched), read in the draw phase, and it costs nothing once the opening is done.
 */
private fun Modifier.revealWipe(opening: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, index: Float): Modifier = drawWithContent {
    val t = homeStage(opening.value, index, length = 0.42f)
    if (t >= 1f) {
        drawContent()
    } else if (t > 0f) {
        val eased = 1f - (1f - t) * (1f - t) * (1f - t)
        clipRect(right = size.width * eased) { this@drawWithContent.drawContent() }
    }
}

/** fades and lifts an element in at its turn in the opening; read in the draw phase, so nothing recomposes */
private fun Modifier.homeStaged(opening: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, index: Float, scaleFrom: Float = 1f): Modifier = graphicsLayer {
    val t = homeStage(opening.value, index)
    val eased = 1f - (1f - t) * (1f - t) * (1f - t)
    alpha = eased
    translationY = (1f - eased) * 18.dp.toPx()
    if (scaleFrom != 1f) {
        val sc = scaleFrom + (1f - scaleFrom) * eased
        scaleX = sc
        scaleY = sc
    }
}

/**
 * The home's living atmosphere: three soft pools of light in the playing song's colours (and REPLAY's warmth) that drift
 * along slow paths, a full cycle every 24 seconds. Circles, not full-screen washes, so little is drawn; its own layer,
 * so the drift redraws only itself. The drift runs only while the home is in front, slows on Battery Saver or heat and
 * stops under minimal motion (rememberSwayClock); colours ease when the song changes.
 */
@Composable
private fun HomeAtmosphere(accent: Color, secondary: Color, modifier: Modifier) {
    // a 24-second drift: 8 steps a second look the same as 60 and cost an eighth of the redraws
    val clock = com.mochyy.mochymusic.etc.art.rememberSwayClock(periodMs = 24_000, fps = 8)
    val second by animateColorAsState(secondary, tween(4_500), label = "atmoSecond")
    androidx.compose.foundation.Canvas(modifier) {
        val t = (clock?.value ?: 0f) * 2f * kotlin.math.PI.toFloat()
        val w = size.width
        val h = size.height
        fun pool(color: Color, alpha: Float, cx: Float, cy: Float, r: Float) {
            val c = Offset(cx, cy)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center = c, radius = r), radius = r, center = c)
        }
        pool(accent, 0.13f, w * (0.82f + 0.06f * kotlin.math.sin(t)), h * (0.10f + 0.03f * kotlin.math.cos(t)), w * 0.75f)
        pool(second, 0.10f, w * (0.10f + 0.07f * kotlin.math.cos(t + 2f)), h * (0.42f + 0.05f * kotlin.math.sin(t + 2f)), w * 0.70f)
        pool(Color(0xFFFF8A65), 0.06f, w * (0.65f + 0.08f * kotlin.math.sin(t + 4f)), h * (0.78f + 0.04f * kotlin.math.cos(t + 4f)), w * 0.65f)
    }
}

/**
 * Where an item sits in its carousel, from -1 (left edge) to 1 (right edge), for the artwork's parallax. Read inside a
 * graphicsLayer, so scrolling redraws the artwork's layer and recomposes nothing.
 */
@Composable
private fun rememberParallax(state: androidx.compose.foundation.lazy.LazyListState): (Any) -> Float = remember(state) {
    { key ->
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == key }
        if (item == null) 0f else {
            val viewport = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            ((item.offset + item.size / 2f - center) / viewport).coerceIn(-1f, 1f)
        }
    }
}

/** the small sound mark by the name: its bars rise once with the greeting and then rest; nothing loops */
@Composable
private fun SoundMark(accent: Color, opening: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>) {
    androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
        val rise = homeStage(opening.value, 3.6f, 0.4f)
        val heights = listOf(0.35f, 0.75f, 1f, 0.6f, 0.4f)
        val gap = size.width / (heights.size * 2f)
        heights.forEachIndexed { i, hgt ->
            val barH = size.height * hgt * (0.25f + 0.75f * rise)
            val x = gap / 2 + i * gap * 2
            drawLine(accent, Offset(x + gap / 2, size.height / 2 - barH / 2), Offset(x + gap / 2, size.height / 2 + barH / 2), strokeWidth = gap, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

/**
 * A section rises in (fade and 24 dp) the first time it's shown, then never again, even after scrolling away and back:
 * [revealed] remembers. With reduced motion it only fades, and with minimal motion it's simply there.
 */
@Composable
private fun Reveal(key: String, revealed: androidx.compose.runtime.MutableState<Set<String>>, motion: MotionLevel, content: @Composable () -> Unit) {
    if (motion == MotionLevel.Minimal || key in revealed.value) {
        content()
        return
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(if (motion == MotionLevel.Full) 460 else 260, easing = FastOutSlowInEasing))
        revealed.value = revealed.value + key
    }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value
            if (motion == MotionLevel.Full) translationY = (1f - progress.value) * 24.dp.toPx()
        },
    ) { content() }
}

@Composable
private fun pressScale(): Pair<MutableInteractionSource, () -> Float> {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.62f, stiffness = 650f), label = "homePress")
    return source to { scale.value }
}

/** artwork that fades in once it's decoded (not under minimal motion), sized by its slot so no oversized bitmap is kept */
@Composable
private fun Artwork(url: Any?, modifier: Modifier, motion: MotionLevel, contentScale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val request = remember(url, motion) {
        ImageRequest.Builder(context).data(url).crossfade(if (motion == MotionLevel.Minimal) 0 else 220).build()
    }
    AsyncImage(model = request, contentDescription = null, contentScale = contentScale, modifier = modifier)
}

// ---- pieces -------------------------------------------------------------------------------------------

/**
 * REPLAY 2.0 Continue listening: the song REPLAY is on, playing or stopped where it was, with its artwork, its real
 * progress and play/pause. The progress is read from the player once a second, and only while the card is on screen.
 */
@Composable
private fun ContinueCard(accent: Color, motion: MotionLevel) {
    val connection = LocalPlayerConnection.current ?: return
    val song = connection.mediaMetadata.collectAsStateWithLifecycle().value ?: return
    val playing by connection.isPlaying.collectAsStateWithLifecycle()
    var progress by remember { mutableStateOf(0f) }
    LaunchedEffect(song.id, playing) {
        while (true) {
            val d = connection.player.duration
            progress = if (d > 0) (connection.player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            if (!playing) break
            kotlinx.coroutines.delay(1_000)
        }
    }
    val shown by animateFloatAsState(progress, tween(900), label = "continueProgress")
    val (source, scale) = pressScale()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .height(80.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.14f), Ink.copy(alpha = 0.04f))))
            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .clickable(interactionSource = source, indication = null) { connection.togglePlayPause() }
            .padding(horizontal = 10.dp),
    ) {
        Artwork(song.thumbnailUrl, Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)), motion)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artists.joinToString { it.name }, color = InkSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Ink.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(RoundedCornerShape(2.dp)).background(accent))
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(42.dp).clip(CircleShape).background(Ink.copy(alpha = 0.10f))) {
            Image(painterResource(if (playing) R.drawable.pause else R.drawable.play), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(20.dp))
        }
    }
}


@Composable
private fun SectionHeader(text: String, accent: Color, icon: Int? = null, note: String? = null, onSeeAll: (() -> Unit)? = null, onPlay: (() -> Unit)? = null) {
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 28.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(22.dp))
            } else {
                Spacer(Modifier.size(width = 4.dp, height = 22.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            }
            Spacer(Modifier.width(10.dp))
            Text(text, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            // REPLAY 2.0: plays the whole section, in its order (one song tapped plays that song's radio instead)
            if (onPlay != null) {
                val (source, scale) = pressScale()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(34.dp)
                        .graphicsLayer { scaleX = scale(); scaleY = scale() }
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(interactionSource = source, indication = null, onClick = onPlay),
                ) {
                    Image(painterResource(R.drawable.play), stringResource(R.string.etc_home_play_section, text), colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.85f)), modifier = Modifier.size(18.dp))
                }
            }
            if (onSeeAll != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onSeeAll).padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.etc_home_see_all), color = InkSoft, fontSize = 13.sp)
                    Image(painterResource(R.drawable.navigate_next), null, colorFilter = ColorFilter.tint(InkSoft), modifier = Modifier.size(18.dp))
                }
            }
        }
        if (note != null) Text(note, color = InkSoft, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp, end = 8.dp))
    }
}

@Composable
private fun QuickTile(icon: Int, label: String, value: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    val pressed by source.collectIsPressedAsState()
    val iconLift by animateFloatAsState(if (pressed) 1.18f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "tileIcon")
    val edgeGlow by animateFloatAsState(if (pressed) 1.6f else 0.55f, tween(180), label = "tileEdgeGlow")
    val songTheme = com.mochyy.mochymusic.etc.theme.LocalSongTheme.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .songEdge(radius = 18.dp, width = 1.dp, glow = edgeGlow, alpha = 0.5f, drift = true, phase = (label.hashCode() and 0xFF) / 255f)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Ink.copy(alpha = 0.075f), Ink.copy(alpha = 0.03f))))
            // soft light rising from the bottom edge in the song's colour
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(songTheme.value.secondary.copy(alpha = 0.24f), Color.Transparent), center = Offset(size.width / 2f, size.height * 1.05f), radius = size.width * 0.9f))
            }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(vertical = 14.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(24.dp).graphicsLayer { scaleX = iconLift; scaleY = iconLift })
        Spacer(Modifier.height(8.dp))
        Text(label, color = Ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // a count that changes rolls to its new value
        AnimatedContent(
            value,
            transitionSpec = { (slideInVertically(tween(260)) { it } + fadeIn(tween(260))) togetherWith (slideOutVertically(tween(200)) { -it } + fadeOut(tween(200))) },
            label = "tileCount",
        ) { v -> Text(v, color = InkSoft, fontSize = 12.sp, maxLines = 1) }
    }
}

/**
 * A song: square artwork (the catalogue's covers are square, so nothing is cropped), title, artist, and the reason it's
 * suggested. The play button turns to pause while this song plays, and the card picks up a soft light in the accent.
 */
@Composable
private fun SongCard(
    item: MediaItem,
    reason: String?,
    accent: Color,
    motion: MotionLevel,
    playing: Boolean,
    current: Boolean = false,
    liked: Boolean = false,
    onLike: (() -> Unit)? = null,
    parallax: () -> Float = { 0f },
    onPlay: () -> Unit,
) {
    val (source, scale) = pressScale()
    val glow by animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "cardGlow")
    Column(
        Modifier
            .width(CardWidth)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clickable(interactionSource = source, indication = null, onClick = onPlay),
    ) {
        Box(
            Modifier
                .size(CardWidth)
                .drawBehind {
                    // a soft pool of light under the artwork: always faint, brighter on the song that's playing
                    drawCircle(
                        Brush.radialGradient(listOf(accent.copy(alpha = 0.10f + 0.22f * glow), Color.Transparent), center = Offset(size.width / 2, size.height * 0.9f), radius = size.width * 0.75f),
                        radius = size.width * 0.75f, center = Offset(size.width / 2, size.height * 0.9f),
                    )
                },
        ) {
            // the artwork drifts a little against the scroll inside its frame (parallax), slightly enlarged so no edge shows
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(CardBg)) {
                Artwork(
                    item.mediaMetadata.artworkUri,
                    Modifier.fillMaxSize().graphicsLayer {
                        val f = if (motion == MotionLevel.Minimal) 0f else parallax()
                        translationX = -f * 10.dp.toPx()
                        scaleX = 1.1f
                        scaleY = 1.1f
                    },
                    motion,
                )
            }
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).border(1.dp, Color.White.copy(alpha = 0.07f + 0.25f * glow), RoundedCornerShape(20.dp)))
            if (current) NowPlayingBars(playing, accent, motion, Modifier.align(Alignment.TopStart).padding(10.dp))
            if (onLike != null) LikeBadge(liked, accent, Modifier.align(Alignment.TopEnd).padding(8.dp), onLike)
            PlayBadge(playing, accent, motion, Modifier.align(Alignment.BottomEnd).padding(10.dp))
        }
        Text(item.mediaMetadata.title?.toString().orEmpty(), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        Text(item.mediaMetadata.artist?.toString().orEmpty(), color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!reason.isNullOrBlank()) Text(reason, color = accent, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
}

// play, or pause on the song that's playing, swapped with a quick scale and fade
@Composable
private fun PlayBadge(playing: Boolean, accent: Color, motion: MotionLevel, modifier: Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .border(1.dp, if (playing) accent else Color.White.copy(alpha = 0.55f), CircleShape),
    ) {
        AnimatedContent(
            targetState = playing,
            transitionSpec = {
                if (motion == MotionLevel.Minimal) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                else (scaleIn(tween(180), initialScale = 0.6f) + fadeIn(tween(180))) togetherWith (scaleOut(tween(140), targetScale = 0.6f) + fadeOut(tween(140)))
            },
            label = "playBadge",
        ) { on ->
            Image(
                painterResource(if (on) R.drawable.pause else R.drawable.play),
                stringResource(if (on) R.string.etc_home_pause else R.string.etc_mix_play),
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** a heart on a song card: it pops as it fills, and only this heart changes when it's tapped */
@Composable
private fun LikeBadge(liked: Boolean, accent: Color, modifier: Modifier, onLike: () -> Unit) {
    val pop = remember { Animatable(1f) }
    LaunchedEffect(liked) {
        if (liked) {
            pop.snapTo(0.7f)
            pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f))
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(onClick = onLike),
    ) {
        Image(
            painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
            stringResource(if (liked) R.string.etc_unlike else R.string.etc_like),
            colorFilter = ColorFilter.tint(if (liked) accent else Color.White),
            modifier = Modifier.size(16.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
        )
    }
}

/** three small bars on the card of the song that's playing; they move only while it plays, and rest when paused */
@Composable
private fun NowPlayingBars(playing: Boolean, accent: Color, motion: MotionLevel, modifier: Modifier) {
    val animate = playing && motion != MotionLevel.Minimal
    // the same low-rate clock as the atmosphere: small bars need no more than 20 steps a second
    val t = if (animate) com.mochyy.mochymusic.etc.art.rememberSwayClock(periodMs = 900, fps = 20) else null
    androidx.compose.foundation.Canvas(
        modifier
            .graphicsLayer { }
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(6.dp),
    ) {
        val phase = (t?.value ?: 0f) * 2f * kotlin.math.PI.toFloat()
        val bw = size.width / 5f
        for (i in 0..2) {
            val level = if (t == null) 0.35f else 0.35f + 0.65f * (0.5f + 0.5f * kotlin.math.sin(phase + i * 2.1f))
            val bh = size.height * level
            drawRoundRect(accent, Offset(i * bw * 2f, size.height - bh), androidx.compose.ui.geometry.Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(bw / 2))
        }
    }
}

/** an album or playlist: square cover, title and a line under it */
@Composable
private fun CoverCard(artwork: String?, title: String, subtitle: String, motion: MotionLevel, parallax: () -> Float = { 0f }, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        Modifier
            .width(CardWidth)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        Box(Modifier.size(CardWidth)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(CardBg)) {
                Artwork(
                    artwork,
                    Modifier.fillMaxSize().graphicsLayer {
                        val f = if (motion == MotionLevel.Minimal) 0f else parallax()
                        translationX = -f * 10.dp.toPx()
                        scaleX = 1.1f
                        scaleY = 1.1f
                    },
                    motion,
                )
            }
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(20.dp)))
        }
        Text(title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        if (subtitle.isNotBlank()) Text(subtitle, color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** a wide editorial card for Made for You: label, title and line on a gradient, the covers on the right, play */
@Composable
private fun FeatureCard(
    eyebrow: String,
    title: String,
    subtitle: String,
    artwork: List<String>,
    accent: Color,
    motion: MotionLevel,
    onPlay: (() -> Unit)?,
    onOpen: () -> Unit,
) {
    val (source, scale) = pressScale()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(300.dp)
            .height(148.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), CardBg, CardBg)))
            .border(1.dp, Hairline, RoundedCornerShape(24.dp))
            .clickable(interactionSource = source, indication = null, onClick = onOpen)
            .padding(16.dp),
    ) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Text(eyebrow.uppercase(), color = accent, fontSize = 10.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, color = Ink, fontSize = 20.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            if (subtitle.isNotBlank()) Text(subtitle, color = InkSoft, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.width(12.dp))
        Box(contentAlignment = Alignment.Center) {
            Mosaic(artwork, 104.dp, motion)
            if (onPlay != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).border(1.dp, accent, CircleShape).clickable(onClick = onPlay),
                ) { Image(painterResource(R.drawable.play), stringResource(R.string.etc_mix_play), colorFilter = ColorFilter.tint(Color.White), modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

/** a mix in Your Mixes: its covers when it's made from history, otherwise its icon on a warm gradient, marked Starter for someone new */
@Composable
private fun MixTile(title: String, subtitle: String, artwork: List<String>, icon: Int, starter: Boolean, accent: Color, motion: MotionLevel, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Box(
        Modifier
            .width(176.dp)
            .height(118.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.34f), Color(0xFF2A1F2C), CardBg)))
            .clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        if (artwork.isNotEmpty()) {
            Artwork(artwork.first(), Modifier.fillMaxSize(), motion)
        } else {
            Image(
                painterResource(icon), null, colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.16f)),
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(56.dp),
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))))
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(20.dp)))
        if (starter) {
            Text(
                stringResource(R.string.etc_home_starter), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** an AI playlist: a pill with a warm edge, so the section reads apart from the mixes above it */
@Composable
private fun AiPill(title: String, subtitle: String, icon: Int, accent: Color, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .widthIn(min = 170.dp)
            .height(64.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), Ink.copy(alpha = 0.04f))))
            .border(1.dp, Brush.horizontalGradient(listOf(accent.copy(alpha = 0.7f), accent.copy(alpha = 0.15f))), RoundedCornerShape(18.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, color = InkSoft, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun MoodTile(label: String, icon: Int, color: Color, onClick: () -> Unit) {
    // REPLAY 2.0: a chip with its icon over the name, tinted in the mood's own colour
    val (source, scale) = pressScale()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .width(86.dp)
            .height(76.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.24f), color.copy(alpha = 0.08f))))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(color), modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// up to four covers in a square
@Composable
private fun Mosaic(urls: List<String>, size: Dp, motion: MotionLevel) {
    val list = urls.take(4)
    if (list.size < 4) {
        Artwork(list.firstOrNull(), Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(CardBg), motion)
        return
    }
    Column(Modifier.size(size).clip(RoundedCornerShape(16.dp))) {
        for (row in 0..1) Row(Modifier.weight(1f)) {
            for (col in 0..1) Artwork(list[row * 2 + col], Modifier.weight(1f).fillMaxSize(), motion)
        }
    }
}

// still placeholders while a row loads: the cards' own shapes, no shimmer loop to keep the page busy
@Composable
private fun SkeletonRow(width: Dp, height: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
        repeat(3) {
            Column(Modifier.width(width).height(height)) {
                Box(Modifier.size(width).clip(RoundedCornerShape(20.dp)).background(Brush.verticalGradient(listOf(Ink.copy(alpha = 0.08f), Ink.copy(alpha = 0.04f)))))
                Box(Modifier.padding(top = 12.dp).width(width * 0.8f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(Ink.copy(alpha = 0.07f)))
                Box(Modifier.padding(top = 8.dp).width(width * 0.5f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Ink.copy(alpha = 0.05f)))
            }
        }
    }
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text, color = InkSoft, fontSize = 14.sp, lineHeight = 20.sp,
        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = 0.04f)).border(1.dp, Hairline, RoundedCornerShape(18.dp)).padding(16.dp),
    )
}

@Composable
private fun RetryNote(text: String, accent: Color, onRetry: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = 0.04f)).border(1.dp, Hairline, RoundedCornerShape(18.dp)).padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Text(text, color = InkSoft, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) { Text(stringResource(R.string.etc_home_retry), color = accent) }
    }
}

@Composable
private fun CustomPlaylistDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var words by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etc_ai_custom_title)) },
        text = {
            Column {
                Text(stringResource(R.string.etc_ai_custom_body), fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = words,
                    onValueChange = { words = it.take(60) },
                    placeholder = { Text(stringResource(R.string.etc_ai_custom_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = { TextButton(enabled = words.isNotBlank(), onClick = { onCreate(words.trim()) }) { Text(stringResource(R.string.etc_ai_custom_make)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_cancel)) } },
    )
}

// ReplayHome.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

/** a section that loads on its own: still loading, failed (with a way to try again), or here */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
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
) : ViewModel() {
    private val _counts = MutableStateFlow(HomeCounts())
    val counts: StateFlow<HomeCounts> = _counts.asStateFlow()
    private val _recent = MutableStateFlow<Load<List<MediaItem>>>(Load.Loading)
    val recent: StateFlow<Load<List<MediaItem>>> = _recent.asStateFlow()
    private val _suggestions = MutableStateFlow<Load<List<Suggestion>>>(Load.Loading)
    val suggestions: StateFlow<Load<List<Suggestion>>> = _suggestions.asStateFlow()
    private val _newReleases = MutableStateFlow<Load<List<AlbumItem>>>(Load.Loading)
    val newReleases: StateFlow<Load<List<AlbumItem>>> = _newReleases.asStateFlow()
    private val _madeForYou = MutableStateFlow<List<ReplayMix>>(emptyList())
    val madeForYou: StateFlow<List<ReplayMix>> = _madeForYou.asStateFlow()
    private val _shelves = MutableStateFlow<List<HomeShelf>>(emptyList())
    val shelves: StateFlow<List<HomeShelf>> = _shelves.asStateFlow()
    private val _playlists = MutableStateFlow<List<HomePlaylist>>(emptyList())
    val playlists: StateFlow<List<HomePlaylist>> = _playlists.asStateFlow()
    private val _newListener = MutableStateFlow(false)
    val newListener: StateFlow<Boolean> = _newListener.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch { loadLibrary() }
        viewModelScope.launch {
            _newListener.value = mixes.historySize() < mixes.enoughHistory
            loadSuggestions()
        }
        viewModelScope.launch { loadNewReleases() }
        viewModelScope.launch {
            // the library mixes REPLAY Intelligence can make from this phone's own listening; each on its own
            val kinds = listOf(MixKind.SuperMix, MixKind.Familiar, MixKind.Discoveries, MixKind.Daylist)
            _madeForYou.value = coroutineScope { kinds.map { async { runCatching { mixes.get(it) }.getOrNull() } }.awaitAll() }.filterNotNull()
        }
        viewModelScope.launch { loadShelves() }
    }

    fun retrySuggestions() = viewModelScope.launch { loadSuggestions(refresh = true) }
    fun retryNewReleases() = viewModelScope.launch { loadNewReleases(refresh = true) }

    private suspend fun loadSuggestions(refresh: Boolean = false) {
        _suggestions.value = Load.Loading
        val list = runCatching { mixes.suggestions(refresh) }.getOrDefault(emptyList())
        _suggestions.value = if (list.isEmpty()) Load.Failed else Load.Ready(list)
    }

    private suspend fun loadNewReleases(refresh: Boolean = false) {
        _newReleases.value = Load.Loading
        val list = CatalogCache.newReleases(refresh).orEmpty()
        _newReleases.value = if (list.isEmpty()) Load.Failed else Load.Ready(list.take(16))
    }

    // the catalogue's own shelves of albums and playlists, beyond the songs used for suggestions
    private suspend fun loadShelves() {
        val home = CatalogCache.home() ?: return
        _shelves.value = home.sections.mapNotNull { section ->
            val albums = section.items.filterIsInstance<AlbumItem>()
            val playlists = section.items.filterIsInstance<PlaylistItem>()
            if (albums.size + playlists.size < 3) null else HomeShelf(section.title, albums.take(12), playlists.take(12))
        }.take(3)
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

    suspend fun newReleases(refresh: Boolean = false): List<AlbumItem>? = withContext(Dispatchers.IO) {
        if (!refresh) releases?.let { (at, list) -> if (System.currentTimeMillis() - at < 6 * 3_600_000L) return@withContext list }
        CatalogBackend.newReleaseAlbums().getOrNull()?.takeIf { it.isNotEmpty() }?.also { releases = System.currentTimeMillis() to it }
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
    val accent by animateColorAsState(lerp(theme.accent, ArtworkPalette.from(seed).accent, 0.35f), tween(400), label = "homeAccent")
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val hour = remember { LocalTime.now().hour }
    // sections rise in once, the first time they're shown; scrolling back never replays it
    val revealed = rememberSaveable { mutableStateOf(setOf<String>()) }
    var customOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val play: (List<MediaItem>, Int, String) -> Unit = { items, index, title ->
        val item = items.getOrNull(index)
        if (item != null && item.mediaId == playingId) connection?.togglePlayPause()
        else if (items.isNotEmpty()) connection?.playQueue(ListQueue(title = title, items = items, startIndex = index))
    }
    val openMix: (MixKind, String?) -> Unit = { kind, query -> navController.navigate(mixRoute(kind, query)) }

    Box(Modifier.fillMaxSize().background(Page)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottom + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // 1. branding, greeting, lit from the top by the playing song's colour (it scrolls away with the header)
            item("header", contentType = "header") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val glow = Brush.radialGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent), center = Offset(size.width * 0.82f, 0f), radius = size.width * 0.95f)
                            val warm = Brush.radialGradient(listOf(Color(0xFFFF8A65).copy(alpha = 0.08f), Color.Transparent), center = Offset(0f, size.height * 0.35f), radius = size.width * 0.7f)
                            onDrawBehind {
                                drawRect(glow)
                                drawRect(warm)
                            }
                        }
                        .padding(top = top + 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        Column(Modifier.weight(1f)) {
                            ReplayWordmark(Modifier.height(22.dp), lit = accent)
                            Text(stringResource(R.string.etc_by_etc_labs), color = InkSoft, fontSize = 10.sp, letterSpacing = 3.sp, modifier = Modifier.padding(top = 5.dp))
                        }
                        Box(
                            Modifier
                                .size(48.dp)
                                .drawBehind { drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent)), radius = size.minDimension * 0.75f) },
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
                                    .border(1.5.dp, accent.copy(alpha = 0.75f), CircleShape)
                                    .clickable { navController.navigate(com.mochyy.mochymusic.etc.profile.ReplayProfileRoute) },
                            )
                        }
                    }
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 16.dp)) {
                        Text(stringResource(greetingFor(hour)), color = InkSoft, fontSize = 20.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                username.ifBlank { stringResource(R.string.etc_home_listener) },
                                color = Ink, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(10.dp))
                            Image(painterResource(R.drawable.graphic_eq), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(26.dp))
                        }
                        Text(stringResource(R.string.etc_about_tagline_short), color = InkSoft, fontSize = 15.sp)
                    }
                }
            }

            // 2. search
            item("search", contentType = "search") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Ink.copy(alpha = 0.06f))
                        .border(1.dp, Ink.copy(alpha = 0.11f), RoundedCornerShape(50))
                        .clickable { navController.navigate(Screens.Search.route) }
                        .padding(horizontal = 18.dp),
                ) {
                    Image(painterResource(R.drawable.search_outline), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.etc_home_search), color = InkSoft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // 3. shortcuts
            item("tiles", contentType = "tiles") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item { QuickTile(R.drawable.favorite_border, stringResource(R.string.etc_home_liked), counts.liked.toString(), accent) { navController.navigate("auto_playlist/liked") } }
                    item { QuickTile(R.drawable.queue_music, stringResource(R.string.etc_home_playlists), counts.playlists.toString(), accent) { navController.navigate("library/playlists") } }
                    item { QuickTile(R.drawable.album, stringResource(R.string.etc_home_albums), counts.albums.toString(), accent) { navController.navigate("library") } }
                    item { QuickTile(R.drawable.artist, stringResource(R.string.etc_home_artists), counts.artists.toString(), accent) { navController.navigate("library") } }
                    item { QuickTile(R.drawable.history, stringResource(R.string.etc_home_history), stringResource(R.string.etc_home_recently), accent) { navController.navigate("history") } }
                    item { QuickTile(R.drawable.download, stringResource(R.string.etc_home_downloads), counts.downloads.toString(), accent) { navController.navigate("auto_playlist/downloaded") } }
                }
            }

            // 4. Suggested for You
            item("suggested_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_suggested), accent) }
            item("suggested", contentType = "song_row") {
                Reveal("suggested", revealed, motion) {
                    when (val s = suggestions) {
                        Load.Loading -> SkeletonRow(CardWidth, CardWidth + 58.dp)
                        Load.Failed -> RetryNote(stringResource(R.string.etc_home_suggest_failed), accent, viewModel::retrySuggestions)
                        is Load.Ready -> {
                            val items = remember(s.value) { s.value.map { it.item } }
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                itemsIndexed(s.value, key = { _, it -> "s" + it.item.mediaId }) { i, suggestion ->
                                    SongCard(
                                        item = suggestion.item, reason = suggestion.reason, accent = accent, motion = motion,
                                        playing = suggestion.item.mediaId == playingId && isPlaying,
                                    ) { play(items, i, "") }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Recently Played
            item("recent_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_recent), accent, onSeeAll = { navController.navigate("history") }) }
            item("recent", contentType = "song_row") {
                Reveal("recent", revealed, motion) {
                    when (val r = recent) {
                        Load.Loading, Load.Failed -> SkeletonRow(CardWidth, CardWidth + 40.dp)
                        is Load.Ready -> if (r.value.isEmpty()) {
                            EmptyNote(stringResource(R.string.etc_home_recent_empty))
                        } else {
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                itemsIndexed(r.value, key = { _, it -> "r" + it.mediaId }) { i, item ->
                                    SongCard(item = item, reason = null, accent = accent, motion = motion, playing = item.mediaId == playingId && isPlaying) { play(r.value, i, "") }
                                }
                            }
                        }
                    }
                }
            }

            // 6. New Releases, from the catalogue: titles, artists and artwork as it gives them (a year only if it has one)
            item("releases_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_new_releases), accent, onSeeAll = { navController.navigate("new_release") }) }
            item("releases", contentType = "album_row") {
                Reveal("releases", revealed, motion) {
                    when (val n = newReleases) {
                        Load.Loading -> SkeletonRow(CardWidth, CardWidth + 40.dp)
                        Load.Failed -> RetryNote(stringResource(R.string.etc_home_releases_failed), accent, viewModel::retryNewReleases)
                        is Load.Ready -> LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(n.value, key = { "n" + it.browseId }) { album ->
                                CoverCard(
                                    artwork = album.thumbnail,
                                    title = album.title,
                                    subtitle = listOfNotNull(album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }, album.year?.toString()).joinToString(" · "),
                                    motion = motion,
                                ) { navController.navigate("album/${album.browseId}") }
                            }
                        }
                    }
                }
            }

            // 7. Made for You: REPLAY Intelligence's mixes from this phone's listening; someone new sees the catalogue's
            // own playlists instead, under the catalogue's shelf name
            val catalogPlaylists = shelves.flatMap { shelf -> shelf.playlists.map { shelf.title to it } }.take(8)
            if (madeForYou.isNotEmpty() || catalogPlaylists.isNotEmpty()) {
                item("mfy_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_made_for_you), accent) }
                item("mfy", contentType = "feature_row") {
                    Reveal("mfy", revealed, motion) {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(madeForYou, key = { "m" + it.kind.name }) { mix ->
                                FeatureCard(
                                    eyebrow = stringResource(madeForYouLabel(mix.kind)),
                                    title = mix.title, subtitle = mix.subtitle, artwork = mix.artwork, accent = accent, motion = motion,
                                    onPlay = { play(mix.songs, 0, mix.title) },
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

            // 8. Your Mixes: Mix 1, Mix 2 and the Daily Mix from this phone's history when there's enough of it, then mixes
            // made from the catalogue's moods (labelled Starter until there's history to rank them by)
            item("mixes_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_your_mixes), accent) }
            item("mixes", contentType = "mix_row") {
                Reveal("mixes", revealed, motion) {
                    val personal = madeForYou.filter { it.kind == MixKind.Familiar || it.kind == MixKind.Discoveries || it.kind == MixKind.Daylist }
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(personal, key = { "p" + it.kind.name }) { mix ->
                            MixTile(
                                title = stringResource(yourMixTitle(mix.kind)), subtitle = mix.subtitle, artwork = mix.artwork,
                                icon = R.drawable.music_note, starter = false, accent = accent, motion = motion,
                            ) { openMix(mix.kind, null) }
                        }
                        items(StarterMixes, key = { "y" + it.title }) { entry ->
                            MixTile(
                                title = stringResource(entry.title), subtitle = stringResource(entry.subtitle), artwork = emptyList(),
                                icon = entry.icon, starter = newListener, accent = accent, motion = motion,
                            ) { openMix(entry.kind, entry.query) }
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

            // 10. Browse by Mood
            item("moods_h", contentType = "header_row") { SectionHeader(stringResource(R.string.etc_home_moods), accent) }
            item("moods", contentType = "mood_grid") {
                Reveal("moods", revealed, motion) {
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(2),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().height(118.dp),
                    ) {
                        items(Moods, key = { "mood" + it.label }) { mood ->
                            MoodTile(stringResource(mood.label), mood.icon, mood.color) {
                                if (mood.query == null) navController.navigate(MoodsRoute) else openMix(MixKind.Query, mood.query)
                            }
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
                                .clickable(interactionSource = source, indication = null) { navController.navigate("library/playlists") },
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

@Composable
private fun SectionHeader(text: String, accent: Color, icon: Int? = null, note: String? = null, onSeeAll: (() -> Unit)? = null) {
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 28.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(22.dp))
            } else {
                Spacer(Modifier.size(width = 4.dp, height = 22.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            }
            Spacer(Modifier.width(10.dp))
            Text(text, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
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
private fun QuickTile(icon: Int, label: String, value: String, accent: Color, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(96.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Ink.copy(alpha = 0.075f), Ink.copy(alpha = 0.03f))))
            .border(1.dp, Hairline, RoundedCornerShape(18.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(vertical = 14.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, color = Ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = InkSoft, fontSize = 12.sp, maxLines = 1)
    }
}

/**
 * A song: square artwork (the catalogue's covers are square, so nothing is cropped), title, artist, and the reason it's
 * suggested. The play button turns to pause while this song plays, and the card picks up a soft light in the accent.
 */
@Composable
private fun SongCard(item: MediaItem, reason: String?, accent: Color, motion: MotionLevel, playing: Boolean, onPlay: () -> Unit) {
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
            Artwork(item.mediaMetadata.artworkUri, Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(CardBg), motion)
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).border(1.dp, Color.White.copy(alpha = 0.07f + 0.25f * glow), RoundedCornerShape(20.dp)))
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

/** an album or playlist: square cover, title and a line under it */
@Composable
private fun CoverCard(artwork: String?, title: String, subtitle: String, motion: MotionLevel, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        Modifier
            .width(CardWidth)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        Box(Modifier.size(CardWidth)) {
            Artwork(artwork, Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(CardBg), motion)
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
    val (source, scale) = pressScale()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(150.dp)
            .fillMaxHeight()
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.26f), color.copy(alpha = 0.06f))))
            .border(1.dp, color.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(color), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

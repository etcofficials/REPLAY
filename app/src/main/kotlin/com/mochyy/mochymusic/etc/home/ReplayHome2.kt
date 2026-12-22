// ReplayHome2.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import coil3.request.allowHardware
import com.etclabs.replay.design.ArtistCircle
import com.etclabs.replay.design.ContinueCard
import com.etclabs.replay.design.CoverCard
import com.etclabs.replay.design.GlassIconButton
import com.etclabs.replay.design.GlassSearchBar
import com.etclabs.replay.design.Glyph
import com.etclabs.replay.design.LineIcon
import com.etclabs.replay.design.Look
import com.etclabs.replay.design.MixCover
import com.etclabs.replay.design.MoodChip
import com.etclabs.replay.design.MoodChips
import com.etclabs.replay.design.SectionTitle
import com.etclabs.replay.design.ShortcutTile
import com.etclabs.replay.design.SongAtmosphere
import com.etclabs.replay.design.SongCard
import com.etclabs.replay.design.SongColours
import com.etclabs.replay.design.SongRowCard
import com.etclabs.replay.design.Vista
import com.etclabs.replay.design.subtle
import com.etclabs.replay.intel.Gem
import com.etclabs.replay.intel.Mix
import com.etclabs.replay.intel.SaavnItem
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.intel.Book
import com.mochyy.mochymusic.etc.intel.MixBookViewModel
import com.mochyy.mochymusic.etc.intel.ReplayMixBook
import com.mochyy.mochymusic.etc.intel.feedRoute
import com.mochyy.mochymusic.etc.intel.languageShelfTitle
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.etc.update.ReplayUpdates
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.ui.theme.extractThemeColor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** an artist this person plays most, from the library */
data class HomeArtist(val id: String, val name: String, val thumbnail: String?)

/**
 * Home's rows from REPLAY's shared recommendation engine (the same as REPLAY for Windows), made in the background in
 * order of cost: songs from the listener's own history first, then the ones that need the catalogue. Each is made once
 * a day and kept; Refresh on Suggested for You moves to a new selection.
 */
@HiltViewModel
class HomeFeedViewModel @Inject constructor(
    val book: ReplayMixBook,
    private val database: MusicDatabase,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : ViewModel() {
    private fun <T> flow() = MutableStateFlow<T?>(null)
    private val _suggested = flow<List<MediaItem>>(); val suggested: StateFlow<List<MediaItem>?> = _suggested.asStateFlow()
    private val _again = flow<List<MediaItem>>(); val again: StateFlow<List<MediaItem>?> = _again.asStateFlow()
    private val _maybe = flow<List<MediaItem>>(); val maybe: StateFlow<List<MediaItem>?> = _maybe.asStateFlow()
    private val _gems = flow<List<Pair<MediaItem, String>>>(); val gems: StateFlow<List<Pair<MediaItem, String>>?> = _gems.asStateFlow()
    private val _newArtists = flow<List<MediaItem>>(); val newArtists: StateFlow<List<MediaItem>?> = _newArtists.asStateFlow()
    private val _releases = flow<List<SaavnItem>>(); val releases: StateFlow<List<SaavnItem>?> = _releases.asStateFlow()
    private val _shelves = MutableStateFlow<List<Pair<String, List<SaavnItem>>>>(emptyList()); val shelves = _shelves.asStateFlow()
    private val _artists = MutableStateFlow<List<HomeArtist>>(emptyList()); val artists = _artists.asStateFlow()
    /** more to explore after Your Playlists: Bollywood, regional languages, new music in other languages */
    private val _explore = MutableStateFlow<List<Pair<String, List<SaavnItem>>>>(emptyList()); val explore = _explore.asStateFlow()
    // REPLAY 2.0 refresh: which round of Suggested for You / Maybe You Like This is showing today (kept, so reopening the
    // app shows the same songs until the listener refreshes), and how far the regional rows have rotated (a little on
    // every fresh launch and on every refresh). A new day starts again at round 0; mixes and moods follow their own
    // once-a-day schedule in the engine and are never rebuilt by a refresh.
    private val prefs = context.getSharedPreferences("replay_home_feed", android.content.Context.MODE_PRIVATE)
    private val today = java.time.LocalDate.now().toString()
    private var round = if (prefs.getString("day", null) == today) prefs.getInt("round", 0) else 0
    private var rotation = (if (prefs.getString("day", null) == today) prefs.getInt("rotation", 0) else 0) + 1
    init { prefs.edit().putString("day", today).putInt("round", round).putInt("rotation", rotation).apply() }

    private val _refreshing = MutableStateFlow(false); val refreshing = _refreshing.asStateFlow()
    private val refreshGate = kotlinx.coroutines.sync.Mutex()

    /** a daily list shown from a different place each rotation, so the row changes without asking the network again */
    private fun <T> rotated(list: List<T>, take: Int = 20): List<T> {
        if (list.size <= take) return list
        val start = (rotation * 7) % list.size
        return (list.drop(start) + list.take(start)).take(take)
    }

    private val _isNew = MutableStateFlow(false); val isNew = _isNew.asStateFlow()
    val pickedLanguages = MutableStateFlow(book.pickedLanguages)

    init { load() }

    // one row at a time (the cheap, local ones first): a dozen rows reading the network at once made the phone stutter
    private val rowGate = kotlinx.coroutines.sync.Mutex()
    private fun <T> row(name: String, target: MutableStateFlow<T?>, empty: T, make: suspend () -> T) = viewModelScope.launch(com.mochyy.mochymusic.etc.intel.Intel) {
        rowGate.lock()
        try { target.value = runCatching { make() }.onFailure { android.util.Log.w("REPLAY-intel", "home row $name failed", it) }.getOrDefault(empty) } finally { rowGate.unlock() }
    }

    private fun load() {
        viewModelScope.launch(com.mochyy.mochymusic.etc.intel.Intel) {
            val mine = runCatching { favouriteArtists() }.getOrDefault(emptyList())
            _artists.value = mine
            // let the page draw first; then every row on its own, side by side
            delay(900)
            val lib = book.library
            runCatching { _isNew.value = lib.taste().known.size < 8 }
            row("again", _again, emptyList()) { book.mediaItems(lib.listenAgain()) }
            row("gems", _gems, emptyList()) { lib.gems().let { g -> book.mediaItems(g.map(Gem::track)).zip(g.map(Gem::line)) } }
            row("suggested", _suggested, emptyList()) { book.mediaItems(lib.suggestions(round)) }
            row("releases", _releases, emptyList()) { lib.newReleases().also { prefetch(it) } }
            row("maybe", _maybe, emptyList()) { book.mediaItems(lib.maybeYouLike(round)) }
            row("newArtists", _newArtists, emptyList()) { book.mediaItems(lib.discover().take(20)) }
            launch { rowGate.lock(); try { _shelves.value = runCatching { lib.languages().take(3).map { it to rotated(lib.trending(it)) }.filter { it.second.isNotEmpty() } }.getOrDefault(emptyList()).also { rows -> rows.forEach { prefetch(it.second) } } } finally { rowGate.unlock() } }
            // after the personal rows: what's popular and new across India's languages and beyond, one row each
            launch {
                delay(2_500)
                rowGate.lock(); rowGate.unlock()
                loadExplore()
            }

            // artists: the listener's own with real pictures where the library has none; popular ones for someone new
            launch {
                val withPictures = mine.map { a -> if (a.thumbnail.isNullOrBlank()) a.copy(thumbnail = lib.artistPicture(a.name)) else a }
                _artists.value = if (withPictures.size >= 3) withPictures
                else withPictures + runCatching { lib.popularArtists() }.getOrDefault(emptyList()).filter { p -> withPictures.none { it.name.equals(p.first, true) } }.map { HomeArtist("", it.first, it.second) }
            }
        }
    }

    /** more to explore: Bollywood, each regional language, global hits; each from its daily list, rotated */
    private suspend fun loadExplore() {
        val lib = book.library
        val mine = runCatching { lib.languages().take(3) }.getOrDefault(emptyList()).toSet()
        val rows = ArrayList<Pair<String, List<SaavnItem>>>()
        if ("hindi" !in mine) runCatching { lib.trending("hindi") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { rows += "Bollywood Hits" to rotated(it) }
        runCatching { com.etclabs.replay.intel.Saavn.newReleases("hindi") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { rows += "New in Bollywood" to it.take(20) }
        for (l in ExploreLanguages.filter { it !in mine }) {
            runCatching { lib.trending(l) }.getOrNull()?.takeIf { it.size >= 6 }?.let { rows += "Regional · ${com.etclabs.replay.intel.Languages.display(l)}" to rotated(it) }
            _explore.value = rows.toList()
        }
        if ("english" !in mine) runCatching { lib.trending("english") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { rows += "Global Hits" to rotated(it) }
        _explore.value = rows.toList()
    }

    /**
     * Pull to refresh on Home: a new round of Suggested for You and Maybe You Like This (never today's earlier songs), and
     * the regional rows from a different place in their daily lists. One refresh at a time; the mixes, moods, Listen
     * Again and New Releases keep their daily schedule; the music playing and its queue are never touched.
     */
    fun refresh() {
        if (!refreshGate.tryLock()) return
        _refreshing.value = true
        viewModelScope.launch(com.mochyy.mochymusic.etc.intel.Intel) {
            try {
                round++; rotation++
                prefs.edit().putString("day", today).putInt("round", round).putInt("rotation", rotation).apply()
                val lib = book.library
                val sug = runCatching { book.mediaItems(lib.suggestions(round)) }.onFailure { android.util.Log.w("REPLAY-intel", "refresh suggested failed", it) }.getOrNull()
                if (!sug.isNullOrEmpty()) _suggested.value = sug
                _refreshing.value = false
                val may = runCatching { book.mediaItems(lib.maybeYouLike(round)) }.getOrNull()
                if (!may.isNullOrEmpty()) _maybe.value = may
                runCatching { _shelves.value = lib.languages().take(3).map { it to rotated(lib.trending(it)) }.filter { it.second.isNotEmpty() } }
                loadExplore()
            } finally { _refreshing.value = false; refreshGate.unlock() }
        }
    }

    /**
     * Songs from JioSaavn's lists (new releases, language rows, more to explore) are found in REPLAY's catalogue ahead
     * of time, the first few of each row, so a tap plays at once instead of waiting for a search.
     */
    private fun prefetch(items: List<SaavnItem>) = viewModelScope.launch(com.mochyy.mochymusic.etc.intel.Intel) {
        for (i in items.take(8)) runCatching { book.library.playable(i) }
    }

    /** the listener picked (or unpicked) a language on Home: their rows are made again for it */
    fun toggleLanguage(lang: String) {
        val now = book.pickedLanguages.let { if (lang in it) it - lang else it + lang }
        book.pickedLanguages = now
        pickedLanguages.value = now
        listOf(_suggested, _maybe, _newArtists).forEach { it.value = null }
        _releases.value = null
        load()
    }

    /** Suggested for You's own refresh button: the same as pulling Home down */
    fun refreshSuggestions() = refresh()

    /** a JioSaavn item as a song REPLAY can play (found in its own catalogue) */
    suspend fun playable(item: SaavnItem): MediaItem? = withContext(Dispatchers.IO) { book.library.playable(item)?.let { book.mediaItems(listOf(it)).first() } }

    suspend fun playable(items: List<SaavnItem>): List<MediaItem> = book.mediaItems(book.playable(items))

    private fun favouriteArtists(): List<HomeArtist> {
        val db = database.openHelper.readableDatabase
        val since = System.currentTimeMillis() - 180L * 86_400_000L
        return db.query(
            "SELECT a.id, a.name, a.thumbnailUrl FROM event e JOIN song_artist_map m ON m.songId = e.songId JOIN artist a ON a.id = m.artistId " +
                "WHERE e.timestamp >= ? GROUP BY a.id ORDER BY COUNT(*) DESC LIMIT 15", arrayOf<Any>(since),
        ).use { c -> buildList { while (c.moveToNext()) add(HomeArtist(c.getString(0), c.getString(1) ?: "", c.getString(2))) } }
            .filter { it.name.isNotBlank() && !com.etclabs.replay.intel.Languages.isLabel(it.name) }
            // the same artist can have more than one id in the catalogue (a channel and an artist page): shown once
            .distinctBy { com.etclabs.replay.intel.Languages.keyOf(it.name) }
    }
}

/**
 * REPLAY 2.0's Home. At the top, the atmosphere in the playing song's colours (its own artwork as a soft colour field,
 * distant mountains in haze, blossoms out of focus, petals falling), the wordmark, bell and profile, the greeting and
 * the search field. Then, all personal and all real: the library shortcuts, Continue Listening, Suggested for You
 * (individual songs, with New picks), Listen Again, Your Mixes, Browse by Mood, Maybe You Like This, New Releases (real
 * release dates), a row for each of the listener's languages (what's popular in it, their artists first), Your
 * Favourite Artists, Rediscover, New Artists for You, Recently Played and Your Playlists. A row with nothing real in
 * it isn't shown.
 *
 * Two ways to play: one song tapped plays first and then its own radio; Play on a row plays that row in its order.
 * The whole page (background, accents, the atmosphere) takes its colours from the playing song and eases between
 * songs; the still parts of the atmosphere are painted once per song, so scrolling and the petals stay light.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReplayHome2(navController: NavController, viewModel: ReplayHomeViewModel = hiltViewModel(), feed: HomeFeedViewModel = hiltViewModel()) {
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val (username) = rememberPreference(UsernameKey, "")
    val (picture) = rememberPreference(ProfilePicUriKey, "")
    val connection = LocalPlayerConnection.current
    val current = connection?.mediaMetadata?.collectAsStateWithLifecycle()?.value
    val playingId = current?.id
    // read where it's shown (inside each card), so play/pause recomposes those cards, not the whole page
    val isPlayingState = connection?.isPlaying?.collectAsStateWithLifecycle() ?: remember { androidx.compose.runtime.mutableStateOf(false) }
    val isPlaying by isPlayingState
    val motion = rememberMotionLevel()
    val scope = rememberCoroutineScope()

    // the playing song's colours lead everything; with nothing playing, REPLAY's own twilight
    // Home reads the playing song's colours from its own artwork, whatever the app-wide dynamic theme setting is
    val songArt = rememberSongArt(current?.thumbnailUrl)
    val artworkTheme = songArt?.theme
    val colours = remember(artworkTheme, current != null) { if (current == null || artworkTheme == null) SongColours.Replay else SongColours(artworkTheme.primary, artworkTheme.secondary, artworkTheme.deep).subtle() }
    val page by animateColorAsState(colours.page, tween(1_100), label = "homePage")
    val accent by animateColorAsState(colours.accent, tween(1_100), label = "homeAccent")
    val look = Look(accent = accent, ink = Color.White, inkSoft = Color.White.copy(alpha = 0.66f), glass = Color.White.copy(alpha = 0.06f), edge = Color.White.copy(alpha = 0.12f), page = page)

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val hour = remember { LocalTime.now().hour }
    val updates by ReplayUpdates.state.collectAsStateWithLifecycle()
    val updateWaiting = updates is ReplayUpdates.State.Available || updates is ReplayUpdates.State.ReadyToInstall

    val mixBook: MixBookViewModel = hiltViewModel()
    val bookMixes by mixBook.mixes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { mixBook.load() }
    val suggested by feed.suggested.collectAsStateWithLifecycle()
    val again by feed.again.collectAsStateWithLifecycle()
    val maybe by feed.maybe.collectAsStateWithLifecycle()
    val gems by feed.gems.collectAsStateWithLifecycle()
    val newArtists by feed.newArtists.collectAsStateWithLifecycle()
    val releases by feed.releases.collectAsStateWithLifecycle()
    val shelves by feed.shelves.collectAsStateWithLifecycle()
    val artists by feed.artists.collectAsStateWithLifecycle()
    val explore by feed.explore.collectAsStateWithLifecycle()
    val shelves2 by viewModel.shelves.collectAsStateWithLifecycle()

    val playOne: (MediaItem) -> Unit = { item -> if (item.mediaId == playingId) connection?.togglePlayPause() else connection?.playSongRadio(item) }
    val playAll: (List<MediaItem>, String) -> Unit = { items, title -> if (items.isNotEmpty()) connection?.playQueue(ListQueue(title = title, items = items, startIndex = 0)) }
    val playSaavn: (SaavnItem) -> Unit = { item -> scope.launch { feed.playable(item)?.let(playOne) } }
    val playAllSaavn: (List<SaavnItem>, String) -> Unit = { items, title -> scope.launch { playAll(feed.playable(items.take(25)), title) } }

    val screenH = LocalConfiguration.current.screenHeightDp
    val heroH = (screenH * 0.43f).coerceIn(340f, 430f).dp
    val listState = rememberLazyListState()
    val heroVisible by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    var stirred by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(listState.isScrollInProgress, playingId) { stirred = System.currentTimeMillis() }
    // petals keep falling while Home is on screen (they stop only when the scene is scrolled away or the app is closed)
    val petalsOn = true
    val isNew by feed.isNew.collectAsStateWithLifecycle()
    val picked by feed.pickedLanguages.collectAsStateWithLifecycle()
    val recentItems = (recent as? Load.Ready)?.value.orEmpty()
    val tAgain = stringResource(R.string.etc_home_listen_again)
    val tMaybe = stringResource(R.string.etc_home_maybe)
    val tNewArtists = stringResource(R.string.etc_home_new_artists)
    val tRecent = stringResource(R.string.etc_home_recent)
    val tPlayAll = stringResource(R.string.etc_home_play_all)

    // pull down at the top of Home for a fresh round of recommendations (the music keeps playing)
    val motionContext = LocalContext.current
    remember { HomeMotion.detect(motionContext) }
    val refreshing by feed.refreshing.collectAsStateWithLifecycle()
    val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    Box(Modifier.fillMaxSize().background(page).pullToRefresh(state = pullState, isRefreshing = refreshing, onRefresh = { feed.refresh() })) {
        // the playing song's cover, softly blurred, behind the whole page (still: it costs nothing once it has faded in)
        ArtworkBackdrop(if (current != null) songArt?.blurred else null, page)
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = bottom + 28.dp), modifier = Modifier.fillMaxSize()) {
            item("hero", contentType = "hero") {
                Box(Modifier.fillMaxWidth().height(heroH)) {
                    SongAtmosphere(
                        colours, Vista.Home, animate = motion != MotionLevel.Minimal && heroVisible && petalsOn, modifier = Modifier.fillMaxSize(), petalFps = HomeMotion.fps,
                        // over the cover backdrop, the sky and mountains are see-through so the song's artwork glows through
                        // them; without artwork, the colour field as before
                        artwork = if (songArt?.blurred != null) null else current?.thumbnailUrl?.let { url -> { TinyArtwork(url) } },
                        opacity = if (current != null && songArt?.blurred != null) 0.7f else 1f,
                    )
                    Column(Modifier.fillMaxSize().padding(top = top + 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                            Column(Modifier.weight(1f)) {
                                ReplayWordmark(Modifier.height(24.dp), color = Color.White, lit = accent)
                                Text(stringResource(R.string.etc_by_etc_labs), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, letterSpacing = 3.5.sp, modifier = Modifier.padding(top = 5.dp))
                            }
                            Box {
                                GlassIconButton(Glyph.Bell, look, 44.dp, tint = Color.White) { navController.navigate(com.mochyy.mochymusic.etc.update.UpdateRoute) }
                                if (updateWaiting) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(9.dp).clip(CircleShape).background(accent))
                            }
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.size(46.dp).clip(CircleShape).border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape).clickable { navController.navigate(com.mochyy.mochymusic.etc.profile.ReplayProfileRoute) }) {
                                AsyncImage(
                                    model = picture.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" },
                                    contentDescription = stringResource(R.string.etc_home_profile), contentScale = ContentScale.Crop,
                                    placeholder = painterResource(R.drawable.person), error = painterResource(R.drawable.person), modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 26.dp)) {
                            AnimatedContent(greeting(hour), transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(250)) }, label = "greeting") { res ->
                                Text(stringResource(res), color = Color.White.copy(alpha = 0.82f), fontSize = 19.sp)
                            }
                            Text(
                                username.ifBlank { stringResource(R.string.etc_home_listener) }, color = Color.White, fontSize = 36.sp, lineHeight = 40.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            // what's playing, in a line, when something is
                            current?.let { Text("♪  ${it.title} · ${it.artists.joinToString { a -> a.name }}", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                                ?: Text(stringResource(R.string.etc_about_tagline_short), color = Color.White.copy(alpha = 0.72f), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        GlassSearchBar(stringResource(R.string.etc_home_search), look, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp), onClick = { navController.navigateToTab(Screens.Search.route) }) {
                            GlassIconButton(Glyph.Mic, look, 40.dp) { navController.navigateToTab(Screens.Search.route) }
                        }
                    }
                }
            }

            item("tiles", contentType = "tiles") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp)) {
                    ShortcutTile(Glyph.Heart, stringResource(R.string.etc_home_liked), counts.liked.toString(), look, Modifier.weight(1f)) { navController.navigate("auto_playlist/liked") }
                    ShortcutTile(Glyph.Playlist, stringResource(R.string.etc_home_playlists), counts.playlists.toString(), look, Modifier.weight(1f)) { navController.navigate("library/playlists") }
                    ShortcutTile(Glyph.Disc, stringResource(R.string.etc_home_albums), counts.albums.toString(), look, Modifier.weight(1f)) { navController.navigateToTab(Screens.Library.route) }
                    ShortcutTile(Glyph.Person, stringResource(R.string.etc_home_artists), counts.artists.toString(), look, Modifier.weight(1f)) { navController.navigateToTab(Screens.Library.route) }
                }
            }
            item("update", contentType = "update") {
                com.mochyy.mochymusic.etc.update.UpdateAvailableCard { navController.navigate(com.mochyy.mochymusic.etc.update.UpdateRoute) }
                com.mochyy.mochymusic.etc.update.UpdatePrompt { navController.navigate(com.mochyy.mochymusic.etc.update.UpdateRoute) }
            }

            if (isNew) {
                item("pick_h", contentType = "title") { SectionTitle(stringResource(R.string.etc_home_pick_languages), look, subtitle = stringResource(R.string.etc_home_pick_languages_sub)) }
                item("pick", contentType = "pick") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PickLanguages, key = { "p$it" }) { lang ->
                            val on = lang in picked
                            Text(
                                com.etclabs.replay.intel.Languages.display(lang), color = if (on) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(if (on) accent else Color.White.copy(alpha = 0.09f))
                                    .clickable { feed.toggleLanguage(lang) }.padding(horizontal = 16.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }

            if (current != null) {
                item("continue_h", contentType = "title") { SectionTitle(stringResource(R.string.etc_home_continue), look, onAction = { navController.navigate("history") }) }
                item("continue", contentType = "continue") {
                    val progress = rememberProgress(isPlaying, playingId)
                    ContinueCard(
                        current.title, current.artists.joinToString { it.name }, { progress.floatValue }, isPlaying, look,
                        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
                        artwork = { Cover(current.thumbnailUrl, motion) }, onToggle = { connection?.togglePlayPause() }, onClick = { connection?.togglePlayPause() },
                    )
                }
            }

            // 1. Suggested for You: individual songs, three rows across; New picks gives another selection
            item("sug_h", contentType = "title") {
                val title = stringResource(R.string.etc_home_suggested)
                SectionTitle(title, look, subtitle = stringResource(R.string.etc_home_suggested_sub), onRefresh = { feed.refreshSuggestions() }, onPlay = suggested?.takeIf { it.isNotEmpty() }?.let { { playAll(it, title) } }, playLabel = stringResource(R.string.etc_home_play_all), onAction = { navController.navigate(feedRoute("suggested")) })
            }
            item("sug", contentType = "grid") {
                val list = suggested
                if (list == null) LoadingRow(look) else LazyHorizontalGrid(
                    rows = GridCells.Fixed(3), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(200.dp).graphicsLayer(),
                ) {
                    items(list.size, key = { list[it].mediaId }) { i ->
                        val item = list[i]
                        SongRowCard(item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.artist?.toString().orEmpty(), look, width = 290.dp,
                            current = item.mediaId == playingId, playing = isPlaying, artwork = { Cover(item.mediaMetadata.artworkUri?.toString(), motion) }) { playOne(item) }
                    }
                }
            }

            // 2. Listen Again
            songRow(this, "again", tAgain, again, look, playingId, { isPlaying }, motion, playOne, playAll, tPlayAll) { navController.navigate(feedRoute("again")) }

            // 3. Your Mixes: Super Mix and eight more, each with its own identity
            item("mix_h", contentType = "title") { SectionTitle(stringResource(R.string.etc_home_your_mixes), look, onAction = { navController.navigate(com.mochyy.mochymusic.etc.intel.MixesRoute) }) }
            item("mix", contentType = "mix_row") {
                when (val b = bookMixes) {
                    is Book.Ready -> LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(b.value, key = { "x" + it.plan.id }) { mix ->
                            val covers = mix.tracks.mapNotNull { it.artwork }.distinct().take(4)
                            MixCover(
                                mix.plan.title, stringResource(if (mix.plan.starter) R.string.etc_mix_count_starter else R.string.etc_mix_count_today, mix.tracks.size), look,
                                covers.map { url -> val art: @Composable BoxScope.() -> Unit = { Cover(url, motion) }; art }, onPlay = { playAll(mixBook.book.mediaItems(mix.tracks), mix.plan.title) },
                            ) { navController.navigate(com.mochyy.mochymusic.etc.intel.mixRoute(mix.plan.id)) }
                        }
                    }
                    Book.Failed -> Text(stringResource(R.string.etc_mixes_failed), color = look.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp).clickable { mixBook.load(refresh = true) })
                    Book.Loading -> LoadingRow(look, stringResource(R.string.etc_mixes_making))
                }
            }

            // 4. Browse by Mood: each opens the listener's own mood mix (their languages, near their taste)
            item("mood_h", contentType = "title") { SectionTitle(stringResource(R.string.etc_home_moods), look) }
            item("mood", contentType = "mood_row") {
                LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(MoodChips, key = { "m" + it.label }) { m ->
                        MoodChip(m.glyph, m.label, m.color, look) {
                            val mood = m.mood
                            if (mood == null) navController.navigate(com.mochyy.mochymusic.etc.intel.MixesRoute) else navController.navigate(com.mochyy.mochymusic.etc.intel.moodRoute(mood))
                        }
                    }
                }
            }

            // 5. Maybe You Like This
            songRow(this, "maybe", tMaybe, maybe, look, playingId, { isPlaying }, motion, playOne, playAll, tPlayAll) { navController.navigate(feedRoute("maybe")) }

            // 6. New Releases: real release dates, the listener's languages, their artists first
            releases?.takeIf { it.isNotEmpty() }?.let { list ->
                item("rel_h", contentType = "title") {
                    val title = stringResource(R.string.etc_home_new_releases)
                    SectionTitle(title, look, subtitle = stringResource(R.string.etc_home_releases_sub), onPlay = { playAllSaavn(list, title) }, playLabel = stringResource(R.string.etc_home_play_all), onAction = { navController.navigate(feedRoute("releases")) })
                }
                item("rel", contentType = "cover_row") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(list, key = { "r" + it.id }) { r ->
                            CoverCard(r.title, listOfNotNull(r.artist.takeIf { it.isNotBlank() }, r.released?.let(::releaseLine)).joinToString(" · "), look, badge = if (r.released?.isAfter(LocalDate.now().minusDays(8)) == true) "NEW" else null,
                                artwork = { Cover(r.artwork, motion) }) { playSaavn(r) }
                        }
                    }
                }
            }

            // 7–9. a row for each of the listener's languages: Bollywood & Hindi, English, Punjabi…
            shelves.forEach { (lang, list) ->
                item("lang_h_$lang", contentType = "title") {
                    val title = languageShelfTitle(lang)
                    SectionTitle(title, look, subtitle = stringResource(R.string.etc_home_trending_sub), onPlay = { playAllSaavn(list, title) }, playLabel = stringResource(R.string.etc_home_play_all), onAction = { navController.navigate(feedRoute("trend:$lang")) })
                }
                item("lang_$lang", contentType = "song_row") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(list, key = { "t$lang" + it.id }) { s -> SongCard(s.title, s.artist, look, artwork = { Cover(s.artwork, motion) }) { playSaavn(s) } }
                    }
                }
            }

            // 10. more: favourite artists, rediscover, new artists, recently played, playlists
            if (artists.isNotEmpty()) {
                item("art_h", contentType = "title") { SectionTitle(stringResource(if (artists.all { it.id.isEmpty() }) R.string.etc_home_popular_artists else R.string.etc_home_fav_artists), look) }
                item("art", contentType = "artist_row") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(artists, key = { "a" + it.id + it.name }) { a ->
                            ArtistCircle(a.name, look, artwork = { if (!a.thumbnail.isNullOrBlank()) Cover(a.thumbnail, motion) }) {
                                if (a.id.isNotEmpty()) navController.navigate("artist/${a.id}") else navController.navigate(com.mochyy.mochymusic.ui.screens.search.searchRoute(a.name))
                            }
                        }
                    }
                }
            }
            gems?.takeIf { it.isNotEmpty() }?.let { list ->
                item("gem_h", contentType = "title") {
                    val title = stringResource(R.string.etc_home_rediscover)
                    SectionTitle(title, look, subtitle = stringResource(R.string.etc_gems_sub), onPlay = { playAll(list.map { it.first }, title) }, playLabel = stringResource(R.string.etc_home_play_all), onAction = { navController.navigate(com.mochyy.mochymusic.etc.intel.GemsRoute) })
                }
                item("gem", contentType = "song_row") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(list.take(16), key = { "g" + it.first.mediaId }) { (item, line) ->
                            SongCard(item.mediaMetadata.title?.toString().orEmpty(), line, look, current = item.mediaId == playingId, playing = isPlaying, artwork = { Cover(item.mediaMetadata.artworkUri?.toString(), motion) }) { playOne(item) }
                        }
                    }
                }
            }
            songRow(this, "newart", tNewArtists, newArtists, look, playingId, { isPlaying }, motion, playOne, playAll, tPlayAll) { navController.navigate(com.mochyy.mochymusic.etc.intel.DiscoverRoute) }
            songRow(this, "recent", tRecent, recentItems.takeIf { it.isNotEmpty() }, look, playingId, { isPlaying }, motion, playOne, playAll, tPlayAll) { navController.navigate("history") }

            if (playlists.isNotEmpty()) {
                item("pl_h", contentType = "title") { SectionTitle(stringResource(R.string.etc_home_your_playlists), look, onAction = { navController.navigate("library/playlists") }) }
                item("pl", contentType = "cover_row") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(playlists, key = { "l" + it.id }) { p -> CoverCard(p.name, stringResource(R.string.etc_home_songs, p.songs), look, artwork = { Cover(p.artwork, motion) }) { navController.navigate("local_playlist/${p.id}") } }
                    }
                }
            }
            // more to explore: Bollywood, each regional language, new music; then the catalogue's own shelves
            explore.forEach { (title, list) ->
                item("ex_h_$title", contentType = "title") { SectionTitle(title, look, onPlay = { playAllSaavn(list, title) }, playLabel = tPlayAll) }
                item("ex_$title", contentType = "song_row") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(list, key = { "e$title" + it.id }) { s ->
                            if (s.released != null && title.startsWith("New")) CoverCard(s.title, listOfNotNull(s.artist.takeIf { it.isNotBlank() }, releaseLine(s.released)).joinToString(" · "), look, artwork = { Cover(s.artwork, motion) }) { playSaavn(s) }
                            else SongCard(s.title, s.artist, look, artwork = { Cover(s.artwork, motion) }) { playSaavn(s) }
                        }
                    }
                }
            }
            shelves2.forEachIndexed { index, shelf ->
                item("shelf_h$index", contentType = "title") { SectionTitle(shelf.title, look) }
                item("shelf$index", contentType = "cover_row") {
                    LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(shelf.albums, key = { "sa" + it.browseId }) { album -> CoverCard(album.title, album.artists?.joinToString { it.name }.orEmpty(), look, artwork = { Cover(album.thumbnail, motion) }) { navController.navigate("album/${album.browseId}") } }
                        items(shelf.playlists, key = { "sp" + it.id }) { p -> CoverCard(p.title, p.author?.name.orEmpty(), look, artwork = { Cover(p.thumbnail, motion) }) { navController.navigate("online_playlist/${p.id}") } }
                    }
                }
            }

            item("blend", contentType = "blend") {
                Box(Modifier.padding(top = 24.dp)) { com.mochyy.mochymusic.etc.blend.BlendEntryCard { navController.navigate(com.mochyy.mochymusic.etc.blend.BlendHomeRoute) } }
            }
        }
        androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
            state = pullState, isRefreshing = refreshing,
            color = accent, containerColor = page,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = top + 8.dp),
        )
    }
}

/** a row of songs with its title, Play and See all; nothing while it's still being made, nothing if it's empty */
private fun songRow(
    scope: LazyListScope, key: String, title: String, items: List<MediaItem>?, look: Look, playingId: String?, isPlaying: () -> Boolean, motion: MotionLevel,
    playOne: (MediaItem) -> Unit, playAll: (List<MediaItem>, String) -> Unit, playLabel: String, onSeeAll: () -> Unit,
) {
    if (items != null && items.isEmpty()) return
    scope.item("${key}_h", contentType = "title") { SectionTitle(title, look, onPlay = items?.let { { playAll(it, title) } }, playLabel = playLabel, onAction = onSeeAll) }
    scope.item(key, contentType = "song_row") {
        if (items == null) LoadingRow(look) else LazyRow(modifier = Modifier.graphicsLayer(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(items.take(20), key = { "$key" + it.mediaId }) { item ->
                SongCard(item.mediaMetadata.title?.toString().orEmpty(), item.mediaMetadata.artist?.toString().orEmpty(), look,
                    current = item.mediaId == playingId, playing = item.mediaId == playingId && isPlaying(), artwork = { Cover(item.mediaMetadata.artworkUri?.toString(), motion) }) { playOne(item) }
            }
        }
    }
}

/** a placeholder row while songs are being chosen: soft shapes the size of the cards */
@Composable
private fun LoadingRow(look: Look, text: String? = null) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(3) { Box(Modifier.size(148.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(look.ink.copy(alpha = 0.06f))) }
        }
        if (text != null) Text(text, color = look.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun releaseLine(d: LocalDate): String {
    val days = java.time.temporal.ChronoUnit.DAYS.between(d, LocalDate.now())
    return when {
        days <= 0 -> "Today"
        days == 1L -> "Yesterday"
        days < 7 -> "$days days ago"
        else -> d.format(DateTimeFormatter.ofPattern("d MMM"))
    }
}

private fun greeting(hour: Int): Int = when (hour) {
    in 5..11 -> R.string.etc_home_morning
    in 12..16 -> R.string.etc_home_afternoon
    in 17..21 -> R.string.etc_home_evening
    else -> R.string.etc_home_night
}

/** the playing song's progress, read once a second while it plays (only the progress line redraws) */
@Composable
private fun rememberProgress(playing: Boolean, songId: String?): androidx.compose.runtime.MutableFloatState {
    val connection = LocalPlayerConnection.current
    val progress = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(songId, playing) {
        while (connection != null) {
            val d = connection.player.duration
            progress.floatValue = if (d > 0) (connection.player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            if (!playing) break
            delay(1_000)
        }
    }
    return progress
}

/** artwork loaded at about the size it's shown (Coil keeps it in memory and on disk) */
@Composable
private fun Cover(url: Any?, motion: MotionLevel) {
    val context = LocalContext.current
    val request = remember(url, motion) { ImageRequest.Builder(context).data(url).size(360).crossfade(if (motion == MotionLevel.Minimal) 0 else 180).build() }
    AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
}

/** the playing song's artwork shrunk to 24 px and stretched: a soft field of its colours, fading in when the song changes */
@Composable
private fun TinyArtwork(url: String) {
    val context = LocalContext.current
    Crossfade(url, animationSpec = tween(1_100), label = "tinyArt") { u ->
        // exactly 12 px and cached on its own: the image loader otherwise reused the full-size cover, which showed as a photo
        val request = remember(u) { ImageRequest.Builder(context).data(u).size(12, 12).precision(coil3.size.Precision.EXACT).memoryCacheKey("tiny:$u").build() }
        AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, modifier = Modifier.fillMaxSize())
    }
}


/** the languages a new listener can pick on Home */
private val PickLanguages = listOf("punjabi", "hindi", "english", "haryanvi", "bhojpuri", "tamil", "telugu", "marathi", "bengali", "gujarati", "spanish", "korean")

/** the languages "more to explore" offers rows for, after the listener's own */
private val ExploreLanguages = listOf("punjabi", "haryanvi", "bhojpuri", "tamil", "telugu", "marathi", "bengali", "gujarati", "kannada", "malayalam")

/** a song's look, read once from its cover: its palette and its cover softly blurred for Home's backdrop */
private class SongArt(val theme: com.mochyy.mochymusic.etc.theme.SongTheme?, val blurred: androidx.compose.ui.graphics.ImageBitmap?)

/**
 * The most recent covers' looks. A blurred cover is 96 px square (36 KB), so a few are kept and the oldest are let go:
 * going back to a song costs nothing, and no full-size artwork is ever held for the background.
 */
private val songArts = object : LinkedHashMap<String, SongArt>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SongArt>?) = size > 6
}
// palettes are tiny, so more of them are kept than blurred covers
private val artworkThemes = object : LinkedHashMap<String, com.mochyy.mochymusic.etc.theme.SongTheme>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, com.mochyy.mochymusic.etc.theme.SongTheme>?) = size > 64
}

/**
 * The playing song's look, read from its cover decoded once at 96 px off the UI thread: its palette (the colours REPLAY's
 * song themes are built from) and a blurred copy for the backdrop, blurred once here on the small picture and never by
 * the screen. Null until it's read; cached per cover.
 */
@Composable
private fun rememberSongArt(url: String?): SongArt? {
    val context = LocalContext.current
    return androidx.compose.runtime.produceState(url?.let { synchronized(songArts) { songArts[it] } }, url) {
        if (url == null) { value = null; return@produceState }
        synchronized(songArts) { songArts[url] }?.let { value = it; return@produceState }
        val art = withContext(Dispatchers.Default) {
            runCatching {
                val result = coil3.SingletonImageLoader.get(context).execute(
                    ImageRequest.Builder(context).data(url).size(96, 96).precision(coil3.size.Precision.EXACT).allowHardware(false).memoryCacheKey("art96:$url").build(),
                )
                val bitmap = (result.image as? coil3.BitmapImage)?.bitmap ?: return@runCatching null
                val theme = synchronized(artworkThemes) { artworkThemes[url] } ?: com.mochyy.mochymusic.etc.theme.SongThemes.of(bitmap.extractThemeColor())
                synchronized(artworkThemes) { artworkThemes[url] = theme }
                SongArt(theme, blurredCover(bitmap))
            }.getOrNull()
        }
        if (art != null) synchronized(songArts) { songArts[url] = art }
        value = art ?: value
    }.value
}

/** a 96 px cover blurred with three passes of a box blur (close to a gaussian); a few microseconds at this size */
private fun blurredCover(source: android.graphics.Bitmap): androidx.compose.ui.graphics.ImageBitmap {
    val src = if (source.config == android.graphics.Bitmap.Config.ARGB_8888) source else source.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
    val w = src.width; val h = src.height
    val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)
    val radius = (minOf(w, h) / 24).coerceAtLeast(2)
    repeat(3) { boxBlur(px, tmp, w, h, radius, horizontal = true); boxBlur(tmp, px, w, h, radius, horizontal = false) }
    val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    out.setPixels(px, 0, w, 0, 0, w, h)
    return out.asImageBitmap()
}

private fun boxBlur(from: IntArray, to: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
    val lines = if (horizontal) h else w
    val len = if (horizontal) w else h
    val span = 2 * r + 1
    for (line in 0 until lines) {
        fun at(i: Int): Int { val c = i.coerceIn(0, len - 1); return if (horizontal) line * w + c else c * w + line }
        var a = 0; var red = 0; var g = 0; var b = 0
        for (i in -r..r) { val c = from[at(i)]; a += c ushr 24; red += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255 }
        for (i in 0 until len) {
            to[at(i)] = ((a / span) shl 24) or ((red / span) shl 16) or ((g / span) shl 8) or (b / span)
            val add = from[at(i + r + 1)]; val drop = from[at(i - r)]
            a += (add ushr 24) - (drop ushr 24)
            red += ((add shr 16) and 255) - ((drop shr 16) and 255)
            g += ((add shr 8) and 255) - ((drop shr 8) and 255)
            b += (add and 255) - (drop and 255)
        }
    }
}

/**
 * Home's backdrop: the playing song's cover, blurred and spread over the whole screen, fading into the next song's
 * when the song changes, under a dark veil that keeps the page readable (lighter at the top, where the scene is, darker
 * under the rows). It doesn't move or scroll, so after the fade it is never drawn again until the song changes.
 */
@Composable
private fun ArtworkBackdrop(blurred: androidx.compose.ui.graphics.ImageBitmap?, page: Color) {
    Crossfade(blurred, animationSpec = tween(900), label = "homeBackdrop", modifier = Modifier.fillMaxSize().graphicsLayer()) { b ->
        if (b == null) return@Crossfade
        Box(Modifier.fillMaxSize()) {
            androidx.compose.foundation.Image(
                b, contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.78f; scaleX = 1.15f; scaleY = 1.15f },
            )
        }
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to page.copy(alpha = 0.18f), 0.32f to page.copy(alpha = 0.42f), 0.55f to page.copy(alpha = 0.66f), 1f to page.copy(alpha = 0.84f),
            ),
        ),
    )
}

/** what Search needs from REPLAY's recommendations (trending searches, language covers, songs to play), nothing loaded up front */
@HiltViewModel
class SearchFeedViewModel @Inject constructor(val book: ReplayMixBook) : ViewModel()

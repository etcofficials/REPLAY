// RecapScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.recap

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.home.HomeAurora
import com.mochyy.mochymusic.etc.theme.LocalSongTheme
import com.mochyy.mochymusic.etc.theme.SongTheme
import com.mochyy.mochymusic.etc.theme.SongThemes
import com.mochyy.mochymusic.ui.theme.extractThemeColor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

const val RecapRoute = "etc_recap"

sealed interface RecapUi {
    data object Loading : RecapUi
    /** [reason] is why there's no recap; the Home card stays hidden */
    data class None(val reason: RecapEligibility?) : RecapUi
    data class Ready(val recap: Recap, val artwork: Map<String, String?>) : RecapUi
}

/** Reads the month's real listens from the library (nothing else, no network) and works the recap out off the main thread */
@HiltViewModel
class RecapViewModel @Inject constructor(private val database: MusicDatabase) : ViewModel() {
    private val _ui = MutableStateFlow<RecapUi>(RecapUi.Loading)
    val ui: StateFlow<RecapUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            _ui.value = withContext(Dispatchers.IO) { runCatching { load() }.getOrElse { RecapUi.None(null) } }
        }
    }

    private fun load(): RecapUi {
        val now = LocalDateTime.now()
        val month = RecapCalculator.recapMonth(now) ?: return RecapUi.None(null)
        // listens are stored as local date-times kept as if UTC
        val from = month.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val to = month.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val db = database.openHelper.readableDatabase
        // nothing is worked out again while the month's listens are the same as when it last was (and it's the same day, which
        // decides "so far" and the final recap): one cheap count and newest-listen query instead of reading the whole month
        val fingerprint = db.query("SELECT COUNT(*), COALESCE(MAX(timestamp), 0) FROM event WHERE timestamp >= ? AND timestamp < ?", arrayOf<Any>(from, to))
            .use { c -> if (c.moveToFirst()) "${c.getLong(0)}:${c.getLong(1)}:${now.toLocalDate()}" else "" }
        cached?.let { (key, ui) -> if (key == fingerprint) return ui }
        val events = db.query("SELECT songId, timestamp, playTime FROM event WHERE timestamp >= ? AND timestamp < ?", arrayOf<Any>(from, to)).use { c ->
            buildList {
                while (c.moveToNext()) add(RecapEvent(c.getString(0), LocalDateTime.ofEpochSecond(c.getLong(1) / 1000, 0, ZoneOffset.UTC), c.getLong(2)))
            }
        }
        if (events.isEmpty()) return RecapUi.None(RecapEligibility.TooFewListens)
        val titles = HashMap<String, String>()
        val artwork = HashMap<String, String?>()
        val artists = HashMap<String, MutableList<String>>()
        db.query(
            "SELECT s.id, s.title, s.thumbnailUrl, a.name FROM song s " +
                "LEFT JOIN song_artist_map m ON m.songId = s.id LEFT JOIN artist a ON a.id = m.artistId " +
                "WHERE s.id IN (SELECT songId FROM event WHERE timestamp >= ? AND timestamp < ?)",
            arrayOf<Any>(from, to),
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                titles[id] = c.getString(1).orEmpty()
                artwork[id] = c.getString(2)
                c.getString(3)?.takeIf { it.isNotBlank() }?.let { artists.getOrPut(id) { ArrayList() }.add(it) }
            }
        }
        val songs = titles.mapValues { (id, title) -> RecapSong(id, title, artists[id].orEmpty()) }
        val first = HashMap<String, LocalDateTime>()
        db.query(
            "SELECT a.name, MIN(e.timestamp) FROM event e JOIN song_artist_map m ON m.songId = e.songId JOIN artist a ON a.id = m.artistId GROUP BY a.name",
        ).use { c -> while (c.moveToNext()) first[c.getString(0)] = LocalDateTime.ofEpochSecond(c.getLong(1) / 1000, 0, ZoneOffset.UTC) }
        val (why, recap) = RecapCalculator.compute(events, songs, month, now, first)
        return (if (recap == null) RecapUi.None(why) else RecapUi.Ready(recap, artwork)).also { cached = fingerprint to it }
    }

    private companion object {
        @Volatile var cached: Pair<String, RecapUi>? = null
    }
}

/** the quiet card on Home, shown only when there's a real recap to open */
@Composable
fun RecapHomeCard(navController: NavController, viewModel: RecapViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val ready = ui as? RecapUi.Ready ?: return
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val song = LocalSongTheme.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(song.value.primary.copy(alpha = 0.22f), song.value.secondary.copy(alpha = 0.14f))))
            .clickable { navController.navigate(RecapRoute) }.padding(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(if (ready.recap.isFinal) R.string.etc_recap_card_final else R.string.etc_recap_card), color = theme.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.etc_recap_card_sub, ready.recap.totalMinutes / 60, ready.recap.tracksPlayed), color = theme.inkSoft, fontSize = 13.sp)
        }
    }
}

private sealed interface RecapPage {
    data object Intro : RecapPage
    data object Time : RecapPage
    data object Songs : RecapPage
    data object NumberOne : RecapPage
    data object Artists : RecapPage
    data object FavArtist : RecapPage
    data object Personality : RecapPage
    data object Activity : RecapPage
    data object Returned : RecapPage
    data object Discoveries : RecapPage
    data object Soundtrack : RecapPage
    data object Final : RecapPage
}

/**
 * The story's pages. A page appears only when the recap holds real numbers for it; none is padded out. Genres have no
 * page: the library holds no reliable genre for a song, so none is shown.
 */
private fun pagesOf(r: Recap): List<RecapPage> = buildList {
    add(RecapPage.Intro); add(RecapPage.Time)
    if (r.topSongs.isNotEmpty()) { add(RecapPage.Songs); add(RecapPage.NumberOne) }
    if (r.topArtists.isNotEmpty()) { add(RecapPage.Artists); add(RecapPage.FavArtist) }
    if (r.personality != null) add(RecapPage.Personality)
    add(RecapPage.Activity)
    if (r.mostReturned != null) add(RecapPage.Returned)
    if (r.discoveredArtists.isNotEmpty()) add(RecapPage.Discoveries)
    if (r.topSongs.isNotEmpty() || r.topArtists.isNotEmpty()) add(RecapPage.Soundtrack)
    add(RecapPage.Final)
}

/** the card the share button on a page draws, or null when the page has none of its own */
private fun shareKindOf(page: RecapPage): ShareKind? = when (page) {
    RecapPage.Time -> ShareKind.Time
    RecapPage.Songs, RecapPage.NumberOne, RecapPage.Soundtrack -> ShareKind.Songs
    RecapPage.Artists, RecapPage.FavArtist -> ShareKind.Artists
    RecapPage.Personality -> ShareKind.Personality
    else -> null
}

/** the recap as plain text, for sharing the whole thing or one card; only what's really known */
fun recapShareText(context: Context, r: Recap, page: String?): String {
    val month = r.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + r.month.year
    val head = context.getString(if (r.isFinal) R.string.etc_recap_share_head_final else R.string.etc_recap_share_head, month)
    val parts = LinkedHashMap<String, String>()
    parts["time"] = context.getString(R.string.etc_recap_share_time, r.totalMinutes / 60, r.totalMinutes % 60, r.tracksPlayed)
    if (r.topSongs.isNotEmpty()) parts["songs"] = r.topSongs.mapIndexed { i, s -> "${i + 1}. ${s.title} - ${s.artist} (${s.plays}×)" }.joinToString("\n")
    if (r.topArtists.isNotEmpty()) parts["artists"] = r.topArtists.mapIndexed { i, a -> "${i + 1}. ${a.name} (${a.plays}×)" }.joinToString("\n")
    val tail = "REPLAY by ETC Labs"
    val body = if (page != null && page in parts) listOf(parts.getValue(page)) else parts.values.toList()
    return (listOf(head) + body + tail).joinToString("\n\n")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecapScreen(navController: NavController, viewModel: RecapViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val context = LocalContext.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(theme.background)) {
        when (val u = ui) {
            RecapUi.Loading -> Unit
            is RecapUi.None -> Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.etc_recap_none), color = theme.ink, fontSize = 18.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.etc_recap_none_sub, RecapCalculator.MinListens, RecapCalculator.MinSongs, RecapCalculator.MinArtists, RecapCalculator.MinDays), color = theme.inkSoft, fontSize = 14.sp, textAlign = TextAlign.Center)
            }
            is RecapUi.Ready -> {
                val pages = remember(u.recap) { pagesOf(u.recap) }
                val pager = rememberPagerState { pages.size }
                val scope = rememberCoroutineScope()
                var sharing by remember { mutableStateOf<ShareKind?>(null) }
                var cardColors by remember { mutableStateOf(SongThemes.Fallback.primary to SongThemes.Fallback.secondary) }
                Box(
                    Modifier.fillMaxSize().pointerInput(pages.size) {
                        // tap the right of the screen for the next page, the left for the one before (swiping works too)
                        detectTapGestures { offset ->
                            val next = if (offset.x > size.width * 0.35f) pager.currentPage + 1 else pager.currentPage - 1
                            if (next in 0 until pages.size) scope.launch { pager.animateScrollToPage(next) }
                        }
                    },
                ) {
                    HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
                        val page = pages[index]
                        // each card takes the colours of the song it's about, from the cover REPLAY already holds
                        val featured = u.recap.topSongs.firstOrNull()
                        val seed by produceState<Color?>(null, featured?.songId) {
                            val url = featured?.let { u.artwork[it.songId] } ?: return@produceState
                            value = withContext(Dispatchers.IO) { runCatching { coverColor(context, url) }.getOrNull() }
                        }
                        val pageTheme = remember(seed) { mutableStateOf(seed?.let { SongThemes.of(it) } ?: SongThemes.Fallback) }
                        LaunchedEffect(pageTheme.value, pager.currentPage == index) {
                            if (pager.currentPage == index) cardColors = pageTheme.value.primary to pageTheme.value.secondary
                        }
                        CompositionLocalProvider(LocalSongTheme provides pageTheme) {
                            Box(Modifier.fillMaxSize()) {
                                HomeAurora(Modifier.fillMaxSize())
                                RecapCard(
                                    page = page, r = u.recap, t = pageTheme.value, active = pager.currentPage == index, artwork = u.artwork,
                                    modifier = Modifier.fillMaxSize().padding(top = top + 64.dp, start = 28.dp, end = 28.dp, bottom = 72.dp),
                                    onSupport = { navController.navigate(com.mochyy.mochymusic.etc.settings.CommunityRoute) },
                                    onShare = { sharing = ShareKind.Summary },
                                    onReplay = { scope.launch { pager.animateScrollToPage(0) } },
                                )
                            }
                        }
                    }
                }
                // story progress: one segment per page, filled up to the one showing
                Row(Modifier.align(Alignment.TopCenter).padding(top = top + 6.dp, start = 64.dp, end = 64.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pages.indices.forEach { i ->
                        Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(theme.ink.copy(alpha = if (i <= pager.currentPage) 0.9f else 0.25f)))
                    }
                }
                Row(Modifier.align(Alignment.TopEnd).padding(top = top + 14.dp, end = 12.dp)) {
                    val kind = shareKindOf(pages[pager.currentPage])
                    TextPill(stringResource(R.string.etc_recap_share_card), enabled = kind != null) { sharing = kind }
                    Spacer(Modifier.width(8.dp))
                    TextPill(stringResource(R.string.etc_recap_share_all)) { sharing = ShareKind.Summary }
                }
                sharing?.let { kind ->
                    ShareDialog(kind, onDismiss = { sharing = null }) { options ->
                        sharing = null
                        scope.launch {
                            val uri = withContext(Dispatchers.IO) { runCatching { RecapShare.render(context, u.recap, kind, options, cardColors.first.toArgb(), cardColors.second.toArgb()) }.getOrNull() }
                            if (uri != null) shareImage(context, uri) else android.widget.Toast.makeText(context, R.string.etc_recap_share_failed, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(top = top + 8.dp, start = 12.dp).size(44.dp).clip(CircleShape).clickable { navController.navigateUp() }, contentAlignment = Alignment.Center) {
            Text("‹", color = theme.ink, fontSize = 30.sp)
        }
    }
}

private fun shareImage(context: Context, uri: android.net.Uri) {
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri("", uri)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** what goes on the card, chosen before anything is drawn; a single-page card has nothing to choose */
@Composable
private fun ShareDialog(kind: ShareKind, onDismiss: () -> Unit, onShare: (ShareOptions) -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    var options by remember { mutableStateOf(ShareOptions()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.card,
        title = { Text(stringResource(R.string.etc_recap_share_title), color = theme.ink, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                if (kind == ShareKind.Summary) {
                    Text(stringResource(R.string.etc_recap_share_include), color = theme.inkSoft, fontSize = 14.sp)
                    @Composable
                    fun option(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
                        Row(Modifier.fillMaxWidth().clickable { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked, { change(it) })
                            Text(stringResource(label), color = theme.ink, fontSize = 15.sp)
                        }
                    }
                    option(R.string.etc_recap_share_opt_time, options.time) { options = options.copy(time = it) }
                    option(R.string.etc_recap_share_opt_songs, options.songs) { options = options.copy(songs = it) }
                    option(R.string.etc_recap_share_opt_artists, options.artists) { options = options.copy(artists = it) }
                    option(R.string.etc_recap_share_opt_personality, options.personality) { options = options.copy(personality = it) }
                }
                Text(stringResource(R.string.etc_recap_privacy), color = theme.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ onShare(options) }) { Text(stringResource(R.string.etc_recap_share_go), color = theme.accent) } },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { Text(stringResource(android.R.string.cancel), color = theme.inkSoft) } },
    )
}

@Composable
private fun TextPill(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(theme.ink.copy(alpha = if (enabled) 0.12f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = theme.ink.copy(alpha = if (enabled) 1f else 0.4f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

/** the colour REPLAY reads from a cover (the same extractor the player's theme uses), from the cached 112 px image */
private suspend fun coverColor(context: Context, url: String): Color? {
    val result = context.imageLoader.execute(
        ImageRequest.Builder(context).data(url).size(112, 112).allowHardware(false).build(),
    )
    return result.image?.toBitmap()?.extractThemeColor()
}

@Composable
private fun RecapCard(
    page: RecapPage, r: Recap, t: SongTheme, active: Boolean, artwork: Map<String, String?>, modifier: Modifier,
    onSupport: () -> Unit, onShare: () -> Unit, onReplay: () -> Unit,
) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val context = LocalContext.current
    val month = r.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    // 0 until this page is showing, then 1 over about a second: numbers count up and bars grow only while it's in view
    val reveal by androidx.compose.animation.core.animateFloatAsState(if (active) 1f else 0f, androidx.compose.animation.core.tween(if (active) 900 else 200), label = "reveal")
    fun counted(v: Int) = (v * reveal).toInt()
    Column(modifier, verticalArrangement = Arrangement.Center) {
        when (page) {
            RecapPage.Intro -> {
                Text(stringResource(if (r.isFinal) R.string.etc_recap_intro_final else R.string.etc_recap_intro, month), color = theme.inkSoft, fontSize = 18.sp)
                Text(stringResource(R.string.etc_recap_your_month, month.uppercase(), r.month.year), color = theme.ink, fontSize = 44.sp, fontWeight = FontWeight.Bold, lineHeight = 48.sp)
                if (!r.isFinal) Text(stringResource(R.string.etc_recap_so_far), color = t.primary, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
                Text(stringResource(R.string.etc_recap_swipe), color = theme.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 24.dp))
                Text(stringResource(R.string.etc_recap_support), color = t.primary, fontSize = 14.sp, modifier = Modifier.padding(top = 18.dp).clickable { onSupport() })
            }
            RecapPage.Time -> {
                Text(stringResource(R.string.etc_recap_time_head), color = theme.inkSoft, fontSize = 18.sp)
                val minutes = counted(r.totalMinutes)
                Text("${minutes / 60}h ${minutes % 60}m", color = t.primary, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.etc_recap_time_sub, r.tracksPlayed, r.distinctSongs, r.distinctArtists), color = theme.ink, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
                if (r.sessions > 0) Text(stringResource(R.string.etc_recap_time_sessions, r.sessions, r.avgSessionMinutes), color = theme.inkSoft, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            }
            RecapPage.Songs -> {
                Text(stringResource(R.string.etc_recap_top_songs), color = theme.inkSoft, fontSize = 18.sp)
                r.topSongs.forEachIndexed { i, s -> RankRow(i + 1, s.title, "${s.artist} · ${s.plays}×", t, reveal, i) }
            }
            RecapPage.NumberOne -> r.topSongs.firstOrNull()?.let { s ->
                Text(stringResource(R.string.etc_recap_no1_head), color = theme.inkSoft, fontSize = 18.sp)
                artwork[s.songId]?.let { url ->
                    coil3.compose.AsyncImage(
                        model = url, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.padding(vertical = 16.dp).size(200.dp).clip(RoundedCornerShape(20.dp)).background(theme.card)
                            .graphicsLayer { alpha = reveal; scaleX = 0.92f + 0.08f * reveal; scaleY = 0.92f + 0.08f * reveal },
                    )
                }
                Text(s.title, color = theme.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(s.artist, color = theme.inkSoft, fontSize = 17.sp)
                Text(stringResource(R.string.etc_recap_no1_sub, counted(s.plays), s.minutes), color = t.primary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                DayBars(r.numberOneDaily, t, reveal, Modifier.padding(top = 18.dp).fillMaxWidth().height(70.dp))
            }
            RecapPage.Artists -> {
                Text(stringResource(R.string.etc_recap_top_artists), color = theme.inkSoft, fontSize = 18.sp)
                r.topArtists.forEachIndexed { i, a -> RankRow(i + 1, a.name, "${a.plays}×", t, reveal, i) }
            }
            RecapPage.FavArtist -> r.topArtists.firstOrNull()?.let { a ->
                Text(stringResource(R.string.etc_recap_fav_artist_head), color = theme.inkSoft, fontSize = 18.sp)
                Text(a.name, color = t.primary, fontSize = 40.sp, fontWeight = FontWeight.Bold, lineHeight = 44.sp, modifier = Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.etc_recap_fav_artist_sub, counted(a.plays), a.minutes), color = theme.ink, fontSize = 18.sp)
            }
            RecapPage.Personality -> r.personality?.let { p ->
                Text(stringResource(R.string.etc_recap_personality_head), color = theme.inkSoft, fontSize = 18.sp)
                Text(RecapShare.personalityTitle(context, p.kind), color = t.primary, fontSize = 40.sp, fontWeight = FontWeight.Bold, lineHeight = 44.sp, modifier = Modifier.padding(vertical = 10.dp).graphicsLayer { alpha = reveal })
                Text(RecapShare.personalityText(context, p), color = theme.ink, fontSize = 18.sp, modifier = Modifier.graphicsLayer { alpha = reveal })
            }
            RecapPage.Activity -> {
                Text(stringResource(R.string.etc_recap_activity), color = theme.inkSoft, fontSize = 18.sp)
                r.mostActiveDay?.let {
                    Text(stringResource(R.string.etc_recap_busiest, it.dayOfMonth, month, r.mostActiveDayMinutes), color = theme.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
                }
                DayBars(r.dailyMinutes, t, reveal, Modifier.fillMaxWidth().height(140.dp))
            }
            RecapPage.Returned -> r.mostReturned?.let { s ->
                Text(stringResource(R.string.etc_recap_returned_head), color = theme.inkSoft, fontSize = 18.sp)
                Text(s.title, color = theme.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, modifier = Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.etc_recap_returned_sub, s.artist, counted(r.mostReturnedDays)), color = t.primary, fontSize = 17.sp)
            }
            RecapPage.Discoveries -> {
                Text(stringResource(R.string.etc_recap_discoveries_head), color = theme.inkSoft, fontSize = 18.sp)
                Text(stringResource(R.string.etc_recap_discovered, r.artistsDiscovered ?: r.discoveredArtists.size), color = t.primary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 10.dp))
                r.discoveredArtists.forEachIndexed { i, name -> RankRow(i + 1, name, "", t, reveal, i) }
            }
            RecapPage.Soundtrack -> {
                Text(stringResource(R.string.etc_recap_soundtrack_head, month), color = theme.inkSoft, fontSize = 18.sp)
                r.topSongs.take(3).forEachIndexed { i, s -> RankRow(i + 1, s.title, s.artist, t, reveal, i) }
                if (r.topArtists.isNotEmpty()) {
                    Text(stringResource(R.string.etc_recap_top_artists), color = theme.inkSoft, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp))
                    Text(r.topArtists.take(3).joinToString("  ·  ") { it.name }, color = theme.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            RecapPage.Final -> {
                Text(stringResource(R.string.etc_recap_final_head, month), color = theme.ink, fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp)
                if (!r.isFinal) Text(stringResource(R.string.etc_recap_so_far), color = t.primary, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                Text("${r.totalMinutes / 60}h ${r.totalMinutes % 60}m · ${r.tracksPlayed}", color = t.primary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp))
                r.topSongs.firstOrNull()?.let { Text("${it.title} — ${it.artist}", color = theme.ink, fontSize = 16.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp)) }
                r.topArtists.firstOrNull()?.let { Text(it.name, color = theme.inkSoft, fontSize = 15.sp, maxLines = 1) }
                Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextPill(stringResource(R.string.etc_recap_share_all)) { onShare() }
                    TextPill(stringResource(R.string.etc_recap_watch_again)) { onReplay() }
                }
            }
        }
    }
}

/** bars for each day of the month, growing in as the page appears; a day with nothing keeps a thin sliver, never a made-up height */
@Composable
private fun DayBars(values: List<Int>, t: SongTheme, reveal: Float, modifier: Modifier) {
    val max = (values.maxOrNull() ?: 1).coerceAtLeast(1)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        values.forEach { m ->
            Box(Modifier.weight(1f).fillMaxHeight(((m.toFloat() / max) * reveal).coerceAtLeast(0.02f)).clip(RoundedCornerShape(3.dp)).background(Brush.verticalGradient(listOf(t.primary, t.secondary))))
        }
    }
}

@Composable
private fun RankRow(rank: Int, title: String, sub: String, t: SongTheme, reveal: Float, index: Int) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    // each row comes in a little after the one above it
    val shown = ((reveal * 1.6f) - index * 0.15f).coerceIn(0f, 1f)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).graphicsLayer { alpha = shown; translationX = (1f - shown) * 40f }, verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", color = t.primary, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
        Column {
            Text(title, color = theme.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (sub.isNotBlank()) Text(sub, color = theme.inkSoft, fontSize = 13.sp, maxLines = 1)
        }
    }
}

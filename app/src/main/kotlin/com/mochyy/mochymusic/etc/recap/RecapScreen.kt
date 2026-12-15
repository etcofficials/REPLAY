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
        return if (recap == null) RecapUi.None(why) else RecapUi.Ready(recap, artwork)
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
    data object Artists : RecapPage
    data object Activity : RecapPage
    data object Extras : RecapPage
}

private fun pagesOf(r: Recap): List<RecapPage> = buildList {
    add(RecapPage.Intro); add(RecapPage.Time)
    if (r.topSongs.isNotEmpty()) add(RecapPage.Songs)
    if (r.topArtists.isNotEmpty()) add(RecapPage.Artists)
    add(RecapPage.Activity)
    if (r.mostRepeated != null || r.artistsDiscovered != null) add(RecapPage.Extras)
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
                HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
                    val page = pages[index]
                    // each card takes the colours of the song it's about, from the cover REPLAY already holds
                    val featured = when (page) {
                        RecapPage.Songs, RecapPage.Intro, RecapPage.Time, RecapPage.Activity -> u.recap.topSongs.firstOrNull()
                        RecapPage.Artists, RecapPage.Extras -> u.recap.topSongs.firstOrNull()
                    }
                    val seed by produceState<Color?>(null, featured?.songId) {
                        val url = featured?.let { u.artwork[it.songId] } ?: return@produceState
                        value = withContext(Dispatchers.IO) { runCatching { coverColor(context, url) }.getOrNull() }
                    }
                    val pageTheme = remember(seed) { mutableStateOf(seed?.let { SongThemes.of(it) } ?: SongThemes.Fallback) }
                    CompositionLocalProvider(LocalSongTheme provides pageTheme) {
                        Box(Modifier.fillMaxSize()) {
                            HomeAurora(Modifier.fillMaxSize())
                            RecapCard(page, u.recap, pageTheme.value, Modifier.fillMaxSize().padding(top = top + 56.dp, start = 28.dp, end = 28.dp, bottom = 96.dp), onSupport = { navController.navigate(com.mochyy.mochymusic.etc.settings.CommunityRoute) })
                        }
                    }
                }
                // progress dots and sharing
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp).fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    pages.indices.forEach { i ->
                        Box(Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 7.dp).clip(CircleShape).background(theme.ink.copy(alpha = if (i == pager.currentPage) 0.95f else 0.35f)))
                    }
                }
                Row(Modifier.align(Alignment.TopEnd).padding(top = top + 8.dp, end = 12.dp)) {
                    val key = when (pages[pager.currentPage]) { RecapPage.Time -> "time"; RecapPage.Songs -> "songs"; RecapPage.Artists -> "artists"; else -> null }
                    TextPill(stringResource(R.string.etc_recap_share_card), enabled = key != null) { share(context, recapShareText(context, u.recap, key)) }
                    Spacer(Modifier.width(8.dp))
                    TextPill(stringResource(R.string.etc_recap_share_all)) { share(context, recapShareText(context, u.recap, null)) }
                }
            }
        }
        Box(Modifier.padding(top = top + 8.dp, start = 12.dp).size(44.dp).clip(CircleShape).clickable { navController.navigateUp() }, contentAlignment = Alignment.Center) {
            Text("‹", color = theme.ink, fontSize = 30.sp)
        }
    }
}

private fun share(context: Context, text: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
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
private fun RecapCard(page: RecapPage, r: Recap, t: SongTheme, modifier: Modifier, onSupport: () -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val month = r.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    Column(modifier, verticalArrangement = Arrangement.Center) {
        when (page) {
            RecapPage.Intro -> {
                Text(stringResource(if (r.isFinal) R.string.etc_recap_intro_final else R.string.etc_recap_intro, month), color = theme.inkSoft, fontSize = 18.sp)
                Text(stringResource(R.string.etc_recap_your_month, month.uppercase(), r.month.year), color = theme.ink, fontSize = 44.sp, fontWeight = FontWeight.Bold, lineHeight = 48.sp)
                if (!r.isFinal) Text(stringResource(R.string.etc_recap_so_far), color = t.primary, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
                Text(stringResource(R.string.etc_recap_swipe), color = theme.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 24.dp))
                Text(
                    stringResource(R.string.etc_recap_support), color = t.primary, fontSize = 14.sp,
                    modifier = Modifier.padding(top = 18.dp).clickable { onSupport() },
                )
            }
            RecapPage.Time -> {
                Text(stringResource(R.string.etc_recap_time_head), color = theme.inkSoft, fontSize = 18.sp)
                Text("${r.totalMinutes / 60}h ${r.totalMinutes % 60}m", color = t.primary, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.etc_recap_time_sub, r.tracksPlayed, r.distinctSongs, r.distinctArtists), color = theme.ink, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            }
            RecapPage.Songs -> {
                Text(stringResource(R.string.etc_recap_top_songs), color = theme.inkSoft, fontSize = 18.sp)
                r.topSongs.forEachIndexed { i, s -> RankRow(i + 1, s.title, "${s.artist} · ${s.plays}×", t) }
            }
            RecapPage.Artists -> {
                Text(stringResource(R.string.etc_recap_top_artists), color = theme.inkSoft, fontSize = 18.sp)
                r.topArtists.forEachIndexed { i, a -> RankRow(i + 1, a.name, "${a.plays}×", t) }
            }
            RecapPage.Activity -> {
                Text(stringResource(R.string.etc_recap_activity), color = theme.inkSoft, fontSize = 18.sp)
                r.mostActiveDay?.let {
                    Text(stringResource(R.string.etc_recap_busiest, it.dayOfMonth, month, r.mostActiveDayMinutes), color = theme.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
                }
                val max = (r.dailyMinutes.maxOrNull() ?: 1).coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                    r.dailyMinutes.forEach { m ->
                        Box(Modifier.weight(1f).fillMaxHeight(((m.toFloat() / max).coerceAtLeast(0.02f))).clip(RoundedCornerShape(3.dp)).background(Brush.verticalGradient(listOf(t.primary, t.secondary))))
                    }
                }
            }
            RecapPage.Extras -> {
                r.mostRepeated?.let {
                    Text(stringResource(R.string.etc_recap_repeated), color = theme.inkSoft, fontSize = 18.sp)
                    Text(it.title, color = theme.ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.etc_recap_repeated_sub, it.artist, r.mostRepeatedCount), color = theme.inkSoft, fontSize = 15.sp, modifier = Modifier.padding(bottom = 28.dp))
                }
                r.artistsDiscovered?.takeIf { it > 0 }?.let {
                    Text(stringResource(R.string.etc_recap_discovered, it), color = t.primary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun RankRow(rank: Int, title: String, sub: String, t: SongTheme) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", color = t.primary, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
        Column {
            Text(title, color = theme.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(sub, color = theme.inkSoft, fontSize = 13.sp, maxLines = 1)
        }
    }
}

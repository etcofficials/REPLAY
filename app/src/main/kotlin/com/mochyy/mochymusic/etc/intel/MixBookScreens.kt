// MixBookScreens.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.etclabs.replay.intel.Mix
import com.etclabs.replay.intel.Mood
import com.etclabs.replay.intel.Track
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.theme.LocalReplayTheme
import com.mochyy.mochymusic.etc.theme.LocalSongTheme
import com.mochyy.mochymusic.playback.queues.ListQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

const val MixesRoute = "replay_mixes"
const val DiscoverRoute = "replay_discover"
const val GemsRoute = "replay_gems"
/** a Home row's full list: "suggested", "again", "maybe", "releases" or "trend:<language>" */
fun feedRoute(kind: String) = "replay_feed/" + java.net.URLEncoder.encode(kind, "UTF-8")
fun mixRoute(id: String) = "replay_mix/" + java.net.URLEncoder.encode(id, "UTF-8")
fun moodRoute(mood: Mood) = "replay_mood/" + mood.name

/** what a page is showing: still being made, made, or why it couldn't be */
sealed interface Book<out T> {
    data object Loading : Book<Nothing>
    data class Ready<T>(val value: T) : Book<T>
    data object Failed : Book<Nothing>
}

@HiltViewModel
class MixBookViewModel @Inject constructor(val book: ReplayMixBook) : ViewModel() {
    private val _mixes = MutableStateFlow<Book<List<Mix>>>(Book.Loading)
    val mixes = _mixes.asStateFlow()

    fun load(refresh: Boolean = false) = viewModelScope.launch {
        // today's mixes, already made, show at once; making them (once a day) waits until the page has settled
        if (!refresh) book.ready()?.let { _mixes.value = Book.Ready(it); return@launch }
        if (refresh || _mixes.value !is Book.Ready) {
            if (refresh) _mixes.value = Book.Loading else kotlinx.coroutines.delay(2_500)
            // a failure is logged with its real reason, and tried once more before the page says anything
            var made = runCatching { book.mixes(refresh) }.onFailure { android.util.Log.w("REPLAY-intel", "mixes failed", it) }.getOrDefault(emptyList())
            if (made.isEmpty()) {
                kotlinx.coroutines.delay(3_000)
                made = runCatching { book.mixes(true) }.onFailure { android.util.Log.w("REPLAY-intel", "mixes failed again", it) }.getOrDefault(emptyList())
            }
            _mixes.value = if (made.isEmpty()) Book.Failed else Book.Ready(made)
        }
    }
}

/** the Mixes page: Super Mix large, then the eight mixes, made today; Refresh makes them again */
@Composable
fun MixesScreen(navController: NavController, viewModel: MixBookViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val theme = LocalReplayTheme.current
    val mixes by viewModel.mixes.collectAsStateLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val connection = LocalPlayerConnection.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top + 12.dp, bottom = bottom + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().background(theme.background),
    ) {
        item(span = { GridItemSpan(2) }) {
            PageTop(navController, stringResource(R.string.etc_mixes_title), stringResource(R.string.etc_mixes_sub)) {
                Pill(stringResource(R.string.etc_mixes_refresh)) { viewModel.load(refresh = true) }
            }
        }
        when (val m = mixes) {
            Book.Loading -> item(span = { GridItemSpan(2) }) { Making(stringResource(R.string.etc_mixes_making)) }
            Book.Failed -> item(span = { GridItemSpan(2) }) { Note(stringResource(R.string.etc_mixes_failed)) { viewModel.load(refresh = true) } }
            is Book.Ready -> {
                val (first, rest) = m.value.first() to m.value.drop(1)
                item(span = { GridItemSpan(2) }) {
                    MixCard(first, large = true, onPlay = { play(connection, viewModel.book.mediaItems(first.tracks), first.plan.title) }) { navController.navigate(mixRoute(first.plan.id)) }
                }
                items(rest, key = { it.plan.id }) { mix ->
                    MixCard(mix, large = false, onPlay = { play(connection, viewModel.book.mediaItems(mix.tracks), mix.plan.title) }) { navController.navigate(mixRoute(mix.plan.id)) }
                }
            }
        }
    }
}

/** one mix's songs */
@Composable
fun MixScreen(navController: NavController, id: String, viewModel: MixBookViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val mixes by viewModel.mixes.collectAsStateLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    when (val m = mixes) {
        Book.Loading -> TrackPage(navController, "", "", Book.Loading, viewModel.book)
        Book.Failed -> TrackPage(navController, "", "", Book.Failed, viewModel.book)
        is Book.Ready -> {
            val mix = m.value.firstOrNull { it.plan.id == id }
            TrackPage(
                navController,
                mix?.plan?.title.orEmpty(),
                mix?.let { stringResource(R.string.etc_mix_detail_sub, it.plan.description, it.tracks.size) }.orEmpty(),
                if (mix == null) Book.Failed else Book.Ready(mix.tracks.map { it to null }),
                viewModel.book,
            )
        }
    }
}

/** a mood collection, Discover or Forgotten Gems: songs made on opening */
@Composable
fun BookListScreen(navController: NavController, kind: String, viewModel: MixBookViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    var state by remember { mutableStateOf<Book<List<Pair<Track, String?>>>>(Book.Loading) }
    val mood = Mood.entries.firstOrNull { it.name == kind.removePrefix("mood:") }
    LaunchedEffect(kind) {
        state = runCatching {
            when {
                kind == "discover" -> viewModel.book.discover().map { it to null }
                kind == "suggested" -> viewModel.book.library.suggestions(0).map { it to null }
                kind == "again" -> viewModel.book.library.listenAgain().map { it to null }
                kind == "maybe" -> viewModel.book.library.maybeYouLike().map { it to null }
                kind == "releases" -> viewModel.book.library.newReleases().let { r -> viewModel.book.playable(r).map { t -> t to r.firstOrNull { it.title.equals(t.title, true) }?.released?.let { d -> "Released $d" } } }
                kind.startsWith("trend:") -> viewModel.book.playable(viewModel.book.library.trending(kind.removePrefix("trend:"))).map { it to null }
                kind == "gems" -> viewModel.book.gems().map { it.track to it.line }
                mood != null -> viewModel.book.mood(mood).map { it to null }
                else -> emptyList()
            }
        }.fold({ if (it.isEmpty()) Book.Failed else Book.Ready(it) }, { Book.Failed })
    }
    val title = when {
        kind == "suggested" -> stringResource(R.string.etc_home_suggested)
        kind == "again" -> stringResource(R.string.etc_home_listen_again)
        kind == "maybe" -> stringResource(R.string.etc_home_maybe)
        kind == "releases" -> stringResource(R.string.etc_home_new_releases)
        kind.startsWith("trend:") -> languageShelfTitle(kind.removePrefix("trend:"))
        kind == "discover" -> stringResource(R.string.etc_discover_title)
        kind == "gems" -> stringResource(R.string.etc_gems_title)
        else -> mood?.label.orEmpty()
    }
    val sub = when {
        kind == "suggested" || kind == "maybe" -> stringResource(R.string.etc_home_suggested_sub)
        kind == "again" -> stringResource(R.string.etc_home_listen_again_sub)
        kind == "releases" -> stringResource(R.string.etc_home_releases_sub)
        kind.startsWith("trend:") -> stringResource(R.string.etc_home_trending_sub)
        kind == "discover" -> stringResource(R.string.etc_discover_sub)
        kind == "gems" -> stringResource(R.string.etc_gems_sub)
        else -> stringResource(R.string.etc_mood_sub)
    }
    TrackPage(navController, title, sub, state, viewModel.book)
}

// ---- pieces ---------------------------------------------------------------------------------------------

@Composable
private fun TrackPage(navController: NavController, title: String, subtitle: String, state: Book<List<Pair<Track, String?>>>, book: ReplayMixBook) {
    val theme = LocalReplayTheme.current
    val connection = LocalPlayerConnection.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val playingId = connection?.mediaMetadata?.collectAsStateLifecycle()?.value?.id
    LazyColumn(
        contentPadding = PaddingValues(top = top + 12.dp, bottom = bottom + 24.dp),
        modifier = Modifier.fillMaxSize().background(theme.background),
    ) {
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                PageTop(navController, title, subtitle) {}
                if (state is Book.Ready) {
                    val items = remember(state) { book.mediaItems(state.value.map { it.first }) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)) {
                        Pill(stringResource(R.string.etc_mix_play), primary = true) { play(connection, items, title) }
                        Pill(stringResource(R.string.etc_mix_shuffle)) { play(connection, items.shuffled(), title) }
                        Text(stringResource(R.string.etc_collection_count, items.size), color = theme.inkSoft, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterVertically))
                    }
                }
            }
        }
        when (state) {
            Book.Loading -> item { Making(stringResource(R.string.etc_collection_making)) }
            Book.Failed -> item { Note(stringResource(R.string.etc_mix_empty)) {} }
            is Book.Ready -> {
                val items = book.mediaItems(state.value.map { it.first })
                itemsIndexed(state.value, key = { _, it -> it.first.id }) { i, (track, line) ->
                    TrackRow(track, line, track.id == playingId) {
                        // one song picked on its own plays first, then its own radio; Play at the top plays the whole mix
                        if (track.id == playingId) connection?.togglePlayPause() else connection?.playSongRadio(items[i])
                    }
                }
            }
        }
    }
}

private fun play(connection: com.mochyy.mochymusic.playback.PlayerConnection?, items: List<androidx.media3.common.MediaItem>, title: String) {
    if (items.isNotEmpty()) connection?.playQueue(ListQueue(title = title, items = items, startIndex = 0))
}

@Composable
private fun PageTop(navController: NavController, title: String, subtitle: String, action: @Composable () -> Unit) {
    val theme = LocalReplayTheme.current
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { navController.navigateUp() }) {
                androidx.compose.foundation.Image(painterResource(R.drawable.arrow_back), stringResource(R.string.back_button_desc), colorFilter = ColorFilter.tint(theme.ink), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.weight(1f))
            action()
        }
        Text(title, color = theme.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        if (subtitle.isNotBlank()) Text(subtitle, color = theme.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** a mix: a mosaic of its first covers tinted in the song colour, its name, line, song count and a Play button */
@Composable
private fun MixCard(mix: Mix, large: Boolean, onPlay: () -> Unit, onOpen: () -> Unit) {
    val theme = LocalReplayTheme.current
    val song = LocalSongTheme.current.value
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.7f, stiffness = 600f), label = "mixPress")
    val covers = mix.tracks.mapNotNull { it.artwork }.distinct().take(4)
    Column(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(22.dp))
            .background(theme.card)
            .clickable(interactionSource = source, indication = null, onClick = onOpen),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (large) 1.8f else 1f)) {
            // REPLAY 2.0: each mix has its own painting (the same as on Home and on Windows)
            com.etclabs.replay.design.CategoryArt(com.etclabs.replay.design.artFor(mix.plan.theme), Modifier.fillMaxSize(), song.primary, mix.plan.id.hashCode())
            Box(Modifier.matchParentSizeCompat().background(Brush.verticalGradient(listOf(Color.Transparent, song.deep.copy(alpha = 0.55f)))))
            Text(
                mix.plan.title, color = Color.White, fontSize = if (large) 26.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 12.dp, end = 60.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).size(42.dp).clip(CircleShape).background(song.primary).clickable(onClick = onPlay),
            ) {
                androidx.compose.foundation.Image(painterResource(R.drawable.play), stringResource(R.string.etc_mix_play), colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.85f)), modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(mix.plan.description, color = theme.inkSoft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (mix.plan.starter) stringResource(R.string.etc_mix_count_starter, mix.tracks.size) else stringResource(R.string.etc_mix_count_today, mix.tracks.size),
                color = theme.inkSoft.copy(alpha = 0.8f), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxSize()

@Composable
private fun Mosaic(urls: List<String>) {
    val theme = LocalReplayTheme.current
    when {
        urls.isEmpty() -> Box(Modifier.fillMaxSize().background(theme.elevated))
        urls.size < 4 -> AsyncImage(urls.first(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else -> Column(Modifier.fillMaxSize()) {
            for (r in 0..1) Row(Modifier.weight(1f)) {
                for (c in 0..1) AsyncImage(urls[r * 2 + c], null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
            }
        }
    }
}

@Composable
private fun TrackRow(track: Track, line: String?, current: Boolean, onClick: () -> Unit) {
    val theme = LocalReplayTheme.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        AsyncImage(track.artwork, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(theme.elevated))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = if (current) LocalSongTheme.current.value.primary else theme.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artists.joinToString(), color = theme.inkSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, color = theme.accent, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun Pill(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val theme = LocalReplayTheme.current
    val accent = LocalSongTheme.current.value.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (primary) accent else theme.card)
            .border(1.dp, if (primary) Color.Transparent else theme.inkSoft.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
    ) { Text(text, color = if (primary) Color.Black.copy(alpha = 0.85f) else theme.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun Making(text: String) {
    val theme = LocalReplayTheme.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(40.dp)) {
        CircularProgressIndicator(color = LocalSongTheme.current.value.primary, modifier = Modifier.size(32.dp))
        Text(text, color = theme.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun Note(text: String, onRetry: () -> Unit) {
    val theme = LocalReplayTheme.current
    Column(Modifier.fillMaxWidth().padding(20.dp)) {
        Text(text, color = theme.inkSoft, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        Pill(stringResource(R.string.etc_home_retry), onClick = onRetry)
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateLifecycle() = collectAsStateWithLifecycle()

/** a language row's name on Home: "Bollywood & Hindi", "Punjabi Music", "English Music" */
fun languageShelfTitle(language: String): String = when (language) {
    "hindi" -> "Bollywood & Hindi"
    else -> com.etclabs.replay.intel.Languages.display(language) + " Music"
}

// ReplayHome.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.intel.MixKind
import com.mochyy.mochymusic.etc.intel.MoodsRoute
import com.mochyy.mochymusic.etc.intel.ReplayMix
import com.mochyy.mochymusic.etc.intel.ReplayMixes
import com.mochyy.mochymusic.etc.intel.mixRoute
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.extensions.toMediaItem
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
data class HomeCounts(val liked: Int = 0, val playlists: Int = 0, val downloads: Int = 0)

@Immutable
data class HomePlaylist(val id: String, val name: String, val songs: Int, val artwork: String?)

@HiltViewModel
class ReplayHomeViewModel @Inject constructor(
    private val database: MusicDatabase,
    private val mixes: ReplayMixes,
) : ViewModel() {
    private val _counts = MutableStateFlow(HomeCounts())
    val counts: StateFlow<HomeCounts> = _counts.asStateFlow()
    private val _recent = MutableStateFlow<List<MediaItem>>(emptyList())
    val recent: StateFlow<List<MediaItem>> = _recent.asStateFlow()
    private val _discovered = MutableStateFlow<List<MediaItem>>(emptyList())
    val discovered: StateFlow<List<MediaItem>> = _discovered.asStateFlow()
    private val _playlists = MutableStateFlow<List<HomePlaylist>>(emptyList())
    val playlists: StateFlow<List<HomePlaylist>> = _playlists.asStateFlow()
    private val _daylist = MutableStateFlow<ReplayMix?>(null)
    val daylist: StateFlow<ReplayMix?> = _daylist.asStateFlow()
    private val _forYou = MutableStateFlow<List<ReplayMix>>(emptyList())
    val forYou: StateFlow<List<ReplayMix>> = _forYou.asStateFlow()
    private val _newListener = MutableStateFlow(false)
    val newListener: StateFlow<Boolean> = _newListener.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch { loadLibrary() }
        viewModelScope.launch {
            _newListener.value = mixes.historySize() < mixes.enoughHistory
            _daylist.value = mixes.get(MixKind.Daylist)
        }
        viewModelScope.launch {
            // each mix on its own, so one slow catalogue call never holds the others back
            val kinds = listOf(MixKind.SuperMix, MixKind.Familiar, MixKind.Discoveries, MixKind.Romance, MixKind.Calm)
            val made = coroutineScope { kinds.map { async { runCatching { mixes.get(it) }.getOrNull() } }.awaitAll() }
            _forYou.value = made.filterNotNull()
        }
    }

    private suspend fun loadLibrary() = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        fun count(sql: String) = db.query(sql).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        _counts.value = HomeCounts(
            liked = count("SELECT COUNT(*) FROM song WHERE liked = 1"),
            playlists = count("SELECT COUNT(*) FROM playlist"),
            downloads = runCatching { count("SELECT COUNT(*) FROM song WHERE isDownloaded = 1") }.getOrDefault(0),
        )
        val recentIds = db.query("SELECT songId FROM event GROUP BY songId ORDER BY MAX(timestamp) DESC LIMIT 14").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        val since = System.currentTimeMillis() - 14 * 86_400_000L
        val discoveredIds = db.query(
            "SELECT songId FROM event GROUP BY songId HAVING MIN(timestamp) >= ? ORDER BY MIN(timestamp) DESC LIMIT 14",
            arrayOf<Any>(since),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        _recent.value = songs(recentIds)
        _discovered.value = songs(discoveredIds - recentIds.take(4).toSet())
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

private val Page: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.background
private val CardBg: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.card
private val Ink: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.ink
private val InkSoft: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.inkSoft

/**
 * REPLAY's home, after ETC Labs' design: the wordmark and the profile, a greeting, search, the four quick tiles, your
 * Daylist, Made for You (Super Mix, Mix 1, Mix 2, Romance Daylist, Calm & Relax), Browse by Mood, Continue Listening,
 * Recently Discovered and Your Playlists. Its accent takes a little of the playing song's colour, fading over 400 ms;
 * the background, text and layout stay REPLAY's own.
 */
@Composable
fun ReplayHome(navController: NavController, viewModel: ReplayHomeViewModel = hiltViewModel()) {
    val counts by viewModel.counts.collectAsState()
    val recent by viewModel.recent.collectAsState()
    val discovered by viewModel.discovered.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val daylist by viewModel.daylist.collectAsState()
    val forYou by viewModel.forYou.collectAsState()
    val newListener by viewModel.newListener.collectAsState()
    val (username) = rememberPreference(UsernameKey, "")
    val (picture) = rememberPreference(ProfilePicUriKey, "")
    val connection = LocalPlayerConnection.current
    val seed = LocalArtworkColor.current
    // subtle: REPLAY peach nudged a third of the way toward the song's own accent
    val accent by animateColorAsState(
        androidx.compose.ui.graphics.lerp(com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.accent, ArtworkPalette.from(seed).accent, 0.35f),
        tween(400),
        label = "homeAccent",
    )
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val play: (List<MediaItem>, Int, String) -> Unit = { items, index, title ->
        if (items.isNotEmpty()) connection?.playQueue(ListQueue(title = title, items = items, startIndex = index))
    }

    LazyColumn(
        contentPadding = PaddingValues(top = top + 8.dp, bottom = 180.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(Page)
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(accent.copy(alpha = 0.10f), Color.Transparent), center = Offset(size.width * 0.8f, 0f), radius = size.width))
            },
    ) {
        item("header") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Column(Modifier.weight(1f)) {
                    ReplayWordmark(Modifier.height(20.dp), lit = accent)
                    Text(stringResource(R.string.etc_by_etc_labs), color = InkSoft, fontSize = 10.sp, letterSpacing = 3.sp, modifier = Modifier.padding(top = 4.dp))
                }
                AsyncImage(
                    model = picture.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" },
                    contentDescription = stringResource(R.string.etc_home_profile),
                    contentScale = ContentScale.Crop,
                    placeholder = painterResource(R.drawable.person),
                    error = painterResource(R.drawable.person),
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, accent.copy(alpha = 0.7f), CircleShape)
                        .clickable { navController.navigate(com.mochyy.mochymusic.etc.profile.ReplayProfileRoute) },
                )
            }
        }
        item("greeting") {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(stringResource(greetingFor(LocalTime.now().hour)), color = InkSoft, fontSize = 20.sp)
                Text(
                    username.ifBlank { stringResource(R.string.etc_home_listener) },
                    color = Ink, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(stringResource(R.string.etc_about_tagline_short), color = InkSoft, fontSize = 15.sp)
            }
        }
        item("search") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(50))
                    .clickable { navController.navigate(Screens.Search.route) }
                    .padding(horizontal = 18.dp),
            ) {
                Image(painterResource(R.drawable.search_outline), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.etc_home_search), color = InkSoft, fontSize = 15.sp)
            }
        }
        item("tiles") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                QuickTile(R.drawable.favorite_border, stringResource(R.string.etc_home_liked), counts.liked.toString(), accent, Modifier.weight(1f)) { navController.navigate("auto_playlist/liked") }
                QuickTile(R.drawable.queue_music, stringResource(R.string.etc_home_playlists), counts.playlists.toString(), accent, Modifier.weight(1f)) { navController.navigate("library/playlists") }
                QuickTile(R.drawable.history, stringResource(R.string.etc_home_history), stringResource(R.string.etc_home_recently), accent, Modifier.weight(1f)) { navController.navigate("history") }
                QuickTile(R.drawable.download, stringResource(R.string.etc_home_downloads), counts.downloads.toString(), accent, Modifier.weight(1f)) { navController.navigate("auto_playlist/downloaded") }
            }
        }
        daylist?.let { mix ->
            item("daylist") {
                FeatureMix(mix, accent, onOpen = { navController.navigate(mixRoute(MixKind.Daylist)) }, onPlay = { play(mix.songs, 0, mix.title) })
            }
        }
        if (newListener) {
            item("start") {
                Text(
                    stringResource(R.string.etc_mix_none),
                    color = InkSoft, fontSize = 14.sp, lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
        if (forYou.isNotEmpty()) {
            item("foryou_h") { SectionHeader(stringResource(R.string.etc_home_for_you), accent) }
            item("foryou") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(forYou, key = { it.kind.name }) { mix ->
                        MixCard(mix, accent) { navController.navigate(mixRoute(mix.kind)) }
                    }
                }
            }
        }
        item("moods_h") { SectionHeader(stringResource(R.string.etc_home_moods), accent) }
        item("moods") {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                MoodButton(R.drawable.bedtime, stringResource(R.string.etc_mood_chill), accent) { navController.navigate(mixRoute(MixKind.Mood, "Chill")) }
                MoodButton(R.drawable.lyrics, stringResource(R.string.etc_mood_focus), accent) { navController.navigate(mixRoute(MixKind.Mood, "Focus")) }
                MoodButton(R.drawable.speed, stringResource(R.string.etc_mood_workout), accent) { navController.navigate(mixRoute(MixKind.Mood, "Workout")) }
                MoodButton(R.drawable.favorite_border, stringResource(R.string.etc_mood_romance), accent) { navController.navigate(mixRoute(MixKind.Romance)) }
                MoodButton(R.drawable.more_horiz, stringResource(R.string.etc_mood_more), accent) { navController.navigate(MoodsRoute) }
            }
        }
        item("blend") { com.mochyy.mochymusic.etc.blend.BlendEntryCard { navController.navigate(com.mochyy.mochymusic.etc.blend.BlendHomeRoute) } }
        if (recent.isNotEmpty()) {
            item("recent_h") { SectionHeader(stringResource(R.string.etc_home_continue), accent) }
            item("recent") { SongRow(recent, accent) { i -> play(recent, i, "") } }
        }
        if (discovered.isNotEmpty()) {
            item("disc_h") { SectionHeader(stringResource(R.string.etc_home_discovered), accent) }
            item("disc") { SongRow(discovered, accent) { i -> play(discovered, i, "") } }
        }
        item("pl_h") { SectionHeader(stringResource(R.string.etc_home_your_playlists), accent) }
        item("pl") {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(playlists, key = { it.id }) { p ->
                    Column(Modifier.width(118.dp).clickable { navController.navigate("local_playlist/${p.id}") }) {
                        Box(Modifier.size(118.dp).clip(RoundedCornerShape(18.dp)).background(CardBg)) {
                            AsyncImage(model = p.artwork, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Text(p.name, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        Text(stringResource(R.string.etc_home_songs, p.songs), color = InkSoft, fontSize = 12.sp)
                    }
                }
                item("new") {
                    Column(Modifier.width(118.dp).clickable { navController.navigate("library/playlists") }) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(118.dp).clip(RoundedCornerShape(18.dp)).background(CardBg).border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))) {
                            Image(painterResource(R.drawable.add), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(30.dp))
                        }
                        Text(stringResource(R.string.etc_home_new_playlist), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

private fun greetingFor(hour: Int): Int = when (hour) {
    in 5..11 -> R.string.etc_home_morning
    in 12..16 -> R.string.etc_home_afternoon
    in 17..21 -> R.string.etc_home_evening
    else -> R.string.etc_home_night
}

@Composable
private fun SectionHeader(text: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 12.dp)) {
        Spacer(Modifier.size(width = 4.dp, height = 22.dp).clip(RoundedCornerShape(2.dp)).background(accent))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun pressScale(): Pair<MutableInteractionSource, () -> Float> {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "homePress")
    return source to { scale.value }
}

@Composable
private fun QuickTile(icon: Int, label: String, value: String, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(18.dp))
            .background(CardBg)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(vertical = 14.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, color = Ink, fontSize = 13.sp, maxLines = 1)
        Text(value, color = InkSoft, fontSize = 12.sp, maxLines = 1)
    }
}

// the Daylist: a wide card, not a banner that fills the screen
@Composable
private fun FeatureMix(mix: ReplayMix, accent: Color, onOpen: () -> Unit, onPlay: () -> Unit) {
    val (source, scale) = pressScale()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(130.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.28f), CardBg)))
            .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(24.dp))
            .clickable(interactionSource = source, indication = null, onClick = onOpen)
            .padding(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.etc_mix_daylist).uppercase(), color = accent, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
            Text(mix.title, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(mix.subtitle, color = InkSoft, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Box(contentAlignment = Alignment.Center) {
            Mosaic(mix.artwork, 92.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).border(1.dp, accent, CircleShape).clickable(onClick = onPlay),
            ) { Image(painterResource(R.drawable.play), stringResource(R.string.etc_mix_play), colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun MixCard(mix: ReplayMix, accent: Color, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        modifier = Modifier
            .width(150.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        Box(Modifier.size(150.dp).clip(RoundedCornerShape(20.dp)).background(CardBg)) {
            Mosaic(mix.artwork, 150.dp)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
            Text(
                mix.title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp, maxLines = 2,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
            )
        }
        Text(mix.subtitle, color = InkSoft, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

// up to four covers in a square
@Composable
private fun Mosaic(urls: List<String>, size: Dp) {
    val list = urls.take(4)
    if (list.size < 4) {
        AsyncImage(model = list.firstOrNull(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(CardBg))
        return
    }
    Column(Modifier.size(size).clip(RoundedCornerShape(16.dp))) {
        for (row in 0..1) Row(Modifier.weight(1f)) {
            for (col in 0..1) AsyncImage(model = list[row * 2 + col], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
        }
    }
}

@Composable
private fun MoodButton(icon: Int, label: String, accent: Color, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.graphicsLayer { scaleX = scale(); scaleY = scale() }.clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(60.dp).clip(CircleShape).background(CardBg).border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
        ) { Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(26.dp)) }
        Text(label, color = Ink, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun SongRow(items: List<MediaItem>, accent: Color, onPlay: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items.size, key = { items[it].mediaId }) { i ->
            val item = items[i]
            Column(Modifier.width(112.dp).clickable { onPlay(i) }) {
                AsyncImage(
                    model = item.mediaMetadata.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(112.dp).clip(RoundedCornerShape(16.dp)).background(CardBg),
                )
                Text(item.mediaMetadata.title?.toString().orEmpty(), color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                Text(item.mediaMetadata.artist?.toString().orEmpty(), color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

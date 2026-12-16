// ReplayLibrary.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.library

import com.mochyy.mochymusic.etc.home.logoLightSweep
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.migration.MigrationRoute
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.ui.screens.settings.importsync.ImportProvidersRoute
import com.mochyy.mochymusic.ui.theme.ArtworkPalette
import com.mochyy.mochymusic.utils.rememberPreference
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Mochy's own library page, kept for its imported-library shelves */
const val ClassicLibraryRoute = "library_classic"

@Immutable
data class LibraryCounts(
    val songs: Int = 0, val playlists: Int = 0, val albums: Int = 0, val artists: Int = 0,
    val recent: Int = 0, val liked: Int = 0, val recentCovers: List<String> = emptyList(),
)

@HiltViewModel
class ReplayLibraryViewModel @Inject constructor(private val database: MusicDatabase) : ViewModel() {
    private val _counts = MutableStateFlow(LibraryCounts())
    val counts: StateFlow<LibraryCounts> = _counts.asStateFlow()

    /** counted each time the page is shown, so a song added in a list is counted on the way back */
    fun refresh() { viewModelScope.launch { load() } }

    private suspend fun load() = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        fun count(sql: String) = runCatching { db.query(sql).use { if (it.moveToFirst()) it.getInt(0) else 0 } }.getOrDefault(0)
        val since = System.currentTimeMillis() - 30 * 86_400_000L
        val covers = runCatching {
            db.query("SELECT thumbnailUrl FROM song WHERE inLibrary IS NOT NULL AND thumbnailUrl IS NOT NULL ORDER BY inLibrary DESC LIMIT 5").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
        }.getOrDefault(emptyList())
        _counts.value = LibraryCounts(
            songs = count("SELECT COUNT(*) FROM song WHERE inLibrary IS NOT NULL"),
            playlists = count("SELECT COUNT(*) FROM playlist"),
            albums = count("SELECT COUNT(*) FROM album WHERE bookmarkedAt IS NOT NULL OR inLibrary IS NOT NULL"),
            artists = count("SELECT COUNT(*) FROM artist WHERE bookmarkedAt IS NOT NULL"),
            recent = count("SELECT COUNT(*) FROM song WHERE inLibrary >= $since"),
            liked = count("SELECT COUNT(*) FROM song WHERE liked = 1"),
            recentCovers = covers,
        )
    }
}

private val Page: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.background
private val CardBg: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.card
private val Ink: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.ink
private val InkSoft: Color @androidx.compose.runtime.Composable get() = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.inkSoft

/**
 * REPLAY's Library, after ETC Labs' design: Your Library, a search of it, Import Your Music, Songs, Playlists, Albums and
 * Artists with their real counts, Recently Added and Liked Songs, plus the way in from Mochy and to the classic library
 * page (with its imported libraries). Each part opens Mochy's own list for it, so sorting, filters and editing all work.
 */
@Composable
fun ReplayLibraryHome(navController: NavController, viewModel: ReplayLibraryViewModel = hiltViewModel()) {
    val counts by viewModel.counts.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refresh() }
    val (picture) = rememberPreference(ProfilePicUriKey, "")
    val accent by animateColorAsState(
        androidx.compose.ui.graphics.lerp(com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current.accent, ArtworkPalette.from(LocalArtworkColor.current).accent, 0.3f),
        tween(400),
        label = "libraryAccent",
    )
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // the page rises in piece by piece the first time it opens in a run of the app (as Home and Settings do), then just appears
    val motion = com.mochyy.mochymusic.etc.perf.rememberMotionLevel()
    val opening = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (libraryEntered || motion == com.mochyy.mochymusic.etc.perf.MotionLevel.Minimal) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (opening.value < 1f) opening.animateTo(1f, tween(if (motion == com.mochyy.mochymusic.etc.perf.MotionLevel.Full) 1_000 else 500, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        libraryEntered = true
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Page)
            .verticalScroll(rememberScrollState())
            .padding(top = top + 8.dp, bottom = 180.dp, start = 18.dp, end = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().libStaged(opening, 0)) {
            Spacer(Modifier.size(46.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ReplayWordmark(Modifier.height(22.dp).logoLightSweep(), lit = accent) }
            AsyncImage(
                model = picture.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" },
                contentDescription = stringResource(R.string.etc_home_profile),
                contentScale = ContentScale.Crop,
                placeholder = painterResource(R.drawable.person),
                error = painterResource(R.drawable.person),
                modifier = Modifier.size(46.dp).clip(CircleShape).clickable { navController.navigate(com.mochyy.mochymusic.etc.profile.ReplayProfileRoute) },
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.libStaged(opening, 1)) {
            Spacer(Modifier.size(width = 5.dp, height = 30.dp).clip(RoundedCornerShape(3.dp)).background(accent))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.etc_lib_title), color = Ink, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        }
        Text(stringResource(R.string.etc_lib_subtitle), color = InkSoft, fontSize = 15.sp, modifier = Modifier.padding(start = 17.dp, top = 2.dp).libStaged(opening, 1))
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.libStaged(opening, 2)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.06f))
                    .clickable { navController.navigate("library/songs") }
                    .padding(horizontal = 18.dp),
            ) {
                Image(painterResource(R.drawable.search_outline), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.etc_lib_search), color = InkSoft, fontSize = 15.sp)
            }
            Spacer(Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f)).clickable { navController.navigate(ClassicLibraryRoute) },
            ) { Image(painterResource(R.drawable.sliders), stringResource(R.string.etc_lib_more), colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(22.dp)) }
        }
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .libStaged(opening, 3)
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.35f), CardBg)))
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(26.dp))
                .padding(22.dp),
        ) {
            Text(stringResource(R.string.etc_lib_import_title), color = Ink, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.etc_lib_import_body), color = InkSoft, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable { navController.navigate(ImportProvidersRoute) }.padding(horizontal = 18.dp, vertical = 11.dp),
                ) {
                    Image(painterResource(R.drawable.cloud), null, colorFilter = ColorFilter.tint(Ink), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.etc_lib_import_now), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50)).clickable { navController.navigate(MigrationRoute) }.padding(horizontal = 16.dp, vertical = 11.dp),
                ) { Text(stringResource(R.string.etc_mig_tile), color = Ink, fontSize = 14.sp) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.libStaged(opening, 4)) {
            CountCard(R.drawable.music_note, stringResource(R.string.etc_lib_songs), counts.songs, Color(0xFFFF5A6E), Modifier.weight(1f)) { navController.navigate("library/songs") }
            CountCard(R.drawable.queue_music, stringResource(R.string.etc_home_playlists), counts.playlists, Color(0xFFA07BFF), Modifier.weight(1f)) { navController.navigate("library/playlists") }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.libStaged(opening, 5)) {
            CountCard(R.drawable.album, stringResource(R.string.etc_lib_albums), counts.albums, Color(0xFFFFA24A), Modifier.weight(1f)) { navController.navigate("library/albums") }
            CountCard(R.drawable.person, stringResource(R.string.etc_lib_artists), counts.artists, Color(0xFF5EE3A1), Modifier.weight(1f)) { navController.navigate("library/artists") }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.libStaged(opening, 6)) { RowCard(R.drawable.add, stringResource(R.string.etc_lib_recent), stringResource(R.string.etc_home_songs, counts.recent), accent, counts.recentCovers) { navController.navigate("library/added") } }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.libStaged(opening, 7)) { RowCard(R.drawable.favorite_border, stringResource(R.string.etc_profile_liked), stringResource(R.string.etc_home_songs, counts.liked), accent, emptyList()) { navController.navigate("auto_playlist/liked") } }
    }
}

/** the Library's opening has played in this run of the app */
private var libraryEntered = false

/** fades and lifts a piece in at its turn; read in the draw phase, so nothing recomposes, and nothing runs once it's done */
private fun Modifier.libStaged(opening: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, index: Int): Modifier =
    graphicsLayer {
        val p = ((opening.value - index * 0.08f) / 0.4f).coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p) * (1f - p)
        alpha = eased
        translationY = (1f - eased) * 20.dp.toPx()
    }

@Composable
private fun CountCard(icon: Int, label: String, value: Int, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(96.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(CardBg, tint.copy(alpha = 0.16f))))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Image(painterResource(icon), null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(label, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("%,d".format(value), color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RowCard(icon: Int, title: String, subtitle: String, accent: Color, covers: List<String>, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(90.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(CardBg)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))) {
            Image(painterResource(icon), null, colorFilter = ColorFilter.tint(accent), modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = InkSoft, fontSize = 14.sp)
        }
        // a fan of the newest covers
        Box(Modifier.width(96.dp).height(56.dp)) {
            covers.take(4).forEachIndexed { i, url ->
                AsyncImage(
                    model = url, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(start = (i * 14).dp).size(48.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                )
            }
        }
        Image(painterResource(R.drawable.chevron_right_px), null, colorFilter = ColorFilter.tint(InkSoft), modifier = Modifier.size(20.dp))
    }
}

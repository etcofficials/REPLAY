// NewReleasesScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.catalog.AlbumItem

/** every new release, the destination of Home's New Releases "See All" (and Explore's), which had no page before */
const val NewReleasesRoute = "new_release"

/**
 * All of the catalogue's new releases in a grid: the same list Home shows the start of (CatalogCache, so opening it
 * costs no extra request), each album opening its own page. While it loads it says so; if it can't load it says why
 * (no connection, an error from the music source, or nothing to show) with Try again: never an endless spinner.
 */
@Composable
fun NewReleasesScreen(navController: NavController) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<Load<List<AlbumItem>>>(Load.Loading, attempt) {
        value = Load.Loading
        value = when (val got = CatalogCache.newReleasesResult(refresh = attempt > 0)) {
            is Fetched.Ok -> Load.Ready(got.value)
            is Fetched.Problem -> Load.Failed(got.why)
        }
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    Column(Modifier.fillMaxSize().background(theme.background)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 12.dp, end = 20.dp, bottom = 8.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable { navController.navigateUp() },
            ) {
                androidx.compose.foundation.Image(
                    painterResource(R.drawable.arrow_back), stringResource(R.string.back_button_desc),
                    colorFilter = ColorFilter.tint(theme.ink), modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.etc_home_new_releases), color = theme.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        when (val s = state) {
            Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = theme.accent) }
            is Load.Failed -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(problemText(s.why)), color = theme.inkSoft, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.etc_home_retry), color = theme.accent) }
            }
            is Load.Ready -> LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // keys are unique: newReleasesResult hands back each album once
                items(s.value, key = { it.browseId }) { album ->
                    Column(Modifier.clickable { navController.navigate("album/${album.browseId}") }) {
                        AsyncImage(
                            model = album.thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(theme.card),
                        )
                        Text(album.title, color = theme.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        val line = listOfNotNull(album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }, album.year?.toString()).joinToString(" · ")
                        if (line.isNotBlank()) Text(line, color = theme.inkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (s.value.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(R.string.etc_home_releases_empty), color = theme.inkSoft)
                }
            }
        }
    }
}

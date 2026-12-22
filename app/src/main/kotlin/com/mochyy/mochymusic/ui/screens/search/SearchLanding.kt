// SearchLanding.kt
// ETC Labs: REPLAY's search landing page, after ETC Labs' emerald search design.

package com.mochyy.mochymusic.ui.screens.search

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.etc.art.Leaf
import com.mochyy.mochymusic.etc.intel.MixKind
import com.mochyy.mochymusic.etc.intel.MoodsRoute
import com.mochyy.mochymusic.etc.intel.mixRoute
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.module.catalog.MoodAndGenres
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.viewmodels.MoodAndGenresViewModel
import com.mochyy.mochymusic.viewmodels.coverKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// REPLAY 2.0: blossom pink (the names stay so the rest of the page needs no change)
private val Green = Color(0xFFF2A7C3)
private val GreenDeep = Color(0xFFD96F9A)

/** a moment: its name and the words REPLAY Intelligence makes its mix from */
private data class Moment(val label: Int, val query: String)

private val Moments = listOf(
    Moment(R.string.search_moment_late_night, "Late night"),
    Moment(R.string.search_moment_romantic, "Romantic evening"),
    Moment(R.string.search_moment_rainy, "Rainy day"),
    Moment(R.string.search_moment_morning, "Morning calm"),
    Moment(R.string.search_moment_road_trip, "Road trip"),
    Moment(R.string.search_moment_study, "Study session"),
    Moment(R.string.search_moment_weekend, "Weekend"),
    Moment(R.string.search_moment_nostalgic, "Nostalgic"),
)

private val PreferredMoods = listOf("chill", "focus", "commute")
private val PreferredGenres = listOf("devotional", "metal", "country & americana", "haryanvi", "dance & electronic")

/**
 * The search landing page (ETC Labs' design): REPLAY's wordmark and the profile, a large "Search" with its subtitle on a
 * deep emerald page with ginkgo leaves at the top right, the large search field (tap to type, the mic to speak), then
 * Explore by Mood, Explore by Genre and Moods & Moments.
 *
 * Every card is real: mood and genre cards are the catalogue's own categories with covers from their own playlists
 * (MoodAndGenresViewModel), and a moment's cover is the catalogue's first playlist for it; tapping opens the category's
 * page, or REPLAY Intelligence's mix for the moment.
 *
 * The page opens in one staggered sequence (background, leaves, heading, field, then each section) once per visit; the
 * leaves sway slowly from their stems (LeafCluster) and fade as the page scrolls away from them.
 */
@Composable
internal fun SearchLanding(
    listState: LazyListState,
    navController: NavController,
    profilePicture: String?,
    placeholder: String,
    onOpenField: () -> Unit,
    onVoice: () -> Unit,
    onProfile: () -> Unit,
    entered: Boolean,
    onEntered: () -> Unit,
    viewModel: MoodAndGenresViewModel = hiltViewModel(),
) {
    val sections by viewModel.moodAndGenres.collectAsState()
    val motion = rememberMotionLevel()
    val top = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val opening = remember { Animatable(if (entered || motion == MotionLevel.Minimal) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (opening.value < 1f) opening.animateTo(1f, tween(if (motion == MotionLevel.Full) 900 else 500, easing = FastOutSlowInEasing))
        onEntered()
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val connection = com.mochyy.mochymusic.LocalPlayerConnection.current
    val current = connection?.mediaMetadata?.collectAsState()?.value
    // the playing song's colours lead the page, as on Home
    val song = com.mochyy.mochymusic.etc.theme.LocalSongTheme.current.value
    val colours = remember(song, current != null) { if (current == null) com.etclabs.replay.design.SongColours.Replay else com.etclabs.replay.design.SongColours(song.primary, song.secondary, song.deep) }
    // Search keeps its own Japanese evening colours; the playing song only leans the accent a little toward its colour
    val page = com.etclabs.replay.design.JapanPalette.page
    val accent by androidx.compose.animation.animateColorAsState(if (current == null) com.etclabs.replay.design.JapanPalette.accent else androidx.compose.ui.graphics.lerp(com.etclabs.replay.design.JapanPalette.accent, colours.accent, 0.3f), tween(1_400), label = "searchAccent")
    val look = com.etclabs.replay.design.Look(accent = accent, page = page)
    // just the mix book (Home's feed model would load all of Home's rows again every time Search opens)
    val feed: com.mochyy.mochymusic.etc.home.SearchFeedViewModel = hiltViewModel()
    val scope = rememberCoroutineScope()
    val recentSearches by com.mochyy.mochymusic.ui.screens.search.RecentSearches.items(context).collectAsState()
    val trendingSearches by androidx.compose.runtime.produceState<List<String>>(emptyList()) { value = runCatching { feed.book.library.topSearches() }.getOrDefault(emptyList()) }

    val groups = sections.orEmpty()
    val moods = remember(groups) { pick(groupLike(groups, "mood") ?: groups.getOrNull(1), PreferredMoods) }
    val genres = remember(groups) { pick(groupLike(groups, "genre") ?: groups.getOrNull(2), PreferredGenres) }
    var allGenres by rememberSaveable { mutableStateOf(false) }
    val sceneH = top + 360.dp
    val sceneGone by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }

    Box(Modifier.fillMaxSize().background(page)) {
        // the song-coloured atmosphere: its artwork as a soft field, a lone snowy peak in haze, petals; it moves up with
        // the page as it scrolls (a layer offset, nothing repainted) and rests once it's gone
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = bottom + 28.dp), modifier = Modifier.fillMaxSize()) {
            // the top of the page: Mount Fuji, the Chureito Pagoda and cherry trees (Olivier Bruchez, CC BY-SA 2.0), graded
            // to a pink evening, the same every time (the playing song only tints the light). It is part of the list, so it
            // moves up exactly as far as the page scrolls; inside it the photo drifts a little slower (depth)
            item("hero", contentType = "hero") {
                Box(Modifier.fillMaxWidth().height(sceneH)) {
                    com.etclabs.replay.design.JapanVista(
                        songTint = if (current == null) null else song.primary, animate = motion != MotionLevel.Minimal && !sceneGone,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            alpha = stage(opening.value, 0, 0.4f)
                            if (listState.firstVisibleItemIndex == 0) translationY = listState.firstVisibleItemScrollOffset * 0.35f
                        },
                    ) {
                        androidx.compose.foundation.Image(
                            painterResource(R.drawable.etc_search_fuji), contentDescription = null, contentScale = ContentScale.Crop,
                            alignment = androidx.compose.ui.BiasAlignment(-0.35f, -0.2f), modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Column(Modifier.fillMaxSize().padding(top = top + 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).staged(opening, 1)) {
                            Column(Modifier.weight(1f)) { ReplayWordmark(Modifier.height(22.dp), color = Color.White, lit = accent) }
                            AsyncImage(
                                model = profilePicture?.let { if (it.contains("://")) it else "file://$it" },
                                contentDescription = stringResource(R.string.etc_home_profile), contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.person), error = painterResource(R.drawable.person),
                                modifier = Modifier.size(42.dp).clip(CircleShape).border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape).clickable(onClick = onProfile),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Column(Modifier.padding(horizontal = 20.dp).staged(opening, 2)) {
                            Text(stringResource(R.string.search), color = Color.White, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
                            Text(stringResource(R.string.search_landing_subtitle), color = Color.White.copy(alpha = 0.82f), fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        // the search field a little higher than before, like Home's
                        com.etclabs.replay.design.GlassSearchBar(placeholder, look, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 64.dp).staged(opening, 3, scaleFrom = 0.97f), onClick = onOpenField) {
                            com.etclabs.replay.design.GlassIconButton(com.etclabs.replay.design.Glyph.Mic, look, 40.dp, tint = Color.White, onClick = onVoice)
                        }
                    }
                }
            }

            // recent searches: tap to open again
            recentSearches?.takeIf { it.isNotEmpty() }?.let { recents ->
                item("recent_h", contentType = "header") { com.etclabs.replay.design.SectionTitle(stringResource(R.string.search_recent_title), look, onAction = { com.mochyy.mochymusic.ui.screens.search.RecentSearches.clear(context) }, action = stringResource(R.string.search_clear)) }
                item("recent", contentType = "row") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(recents.take(15), key = { "rs" + it.id }) { r ->
                            com.etclabs.replay.design.CoverCard(r.title, r.byline.orEmpty(), look, width = 120.dp, artwork = {
                                AsyncImage(model = r.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }) {
                                when (r.kind) {
                                    com.mochyy.mochymusic.ui.screens.search.RecentSearch.Kind.Song -> connection?.playSongRadio(
                                        feed.book.mediaItems(listOf(com.etclabs.replay.intel.Track(r.id, r.title, listOfNotNull(r.byline), 0, r.thumbnailUrl))).first(),
                                    )
                                    com.mochyy.mochymusic.ui.screens.search.RecentSearch.Kind.Album -> navController.navigate("album/${r.id}")
                                    com.mochyy.mochymusic.ui.screens.search.RecentSearch.Kind.Artist -> navController.navigate("artist/${r.id}")
                                    com.mochyy.mochymusic.ui.screens.search.RecentSearch.Kind.Playlist -> navController.navigate("online_playlist/${r.id}")
                                }
                            }
                        }
                    }
                }
            }

            // what people are searching for now (JioSaavn's own list)
            if (trendingSearches.isNotEmpty()) {
                item("trend_h", contentType = "header") { com.etclabs.replay.design.SectionTitle(stringResource(R.string.search_trending_title), look, glyph = com.etclabs.replay.design.Glyph.Sparkle) }
                item("trend", contentType = "row") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(trendingSearches.take(12), key = { "ts$it" }) { q ->
                            Text(q, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.09f)).border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(18.dp))
                                    .clickable { navController.navigate(searchRoute(q)) }.padding(horizontal = 14.dp, vertical = 9.dp))
                        }
                    }
                }
            }

            // Explore by Mood: the catalogue's moods with covers from their own playlists; the moods REPLAY can make
            // personal open the listener's own mood mix
            item("moods_h", contentType = "header") {
                com.etclabs.replay.design.SectionTitle(stringResource(R.string.search_explore_mood), look, Modifier.staged(opening, 4), onAction = { navController.navigate(MoodsRoute) })
            }
            item("moods", contentType = "row") {
                if (moods.isEmpty()) SkeletonCards(150.dp, 96.dp)
                else LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.staged(opening, 4)) {
                    items(moods, key = { "mood" + it.title }) { item -> CategoryTile(item, viewModel, 150.dp, 96.dp) { openMood(navController, item) } }
                }
            }

            // Explore by Language: what's popular in each, artists the listener plays first
            item("lang_h", contentType = "header") { com.etclabs.replay.design.SectionTitle(stringResource(R.string.search_explore_language), look) }
            item("lang", contentType = "row") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(SearchLanguages, key = { "l" + it.first }) { (lang, color) ->
                        val cover by androidx.compose.runtime.produceState<String?>(null, lang) { value = runCatching { feed.book.library.trending(lang).firstOrNull()?.artwork }.getOrNull() }
                        com.etclabs.replay.design.CategoryCover(com.mochyy.mochymusic.etc.intel.languageShelfTitle(lang), Color(color), width = 150.dp, height = 96.dp, artwork = cover?.let { url -> {
                            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } }) { navController.navigate(com.mochyy.mochymusic.etc.intel.feedRoute("trend:$lang")) }
                    }
                }
            }

            // Explore by Genre: two rows across; See all opens every genre below
            item("genres_h", contentType = "header") {
                com.etclabs.replay.design.SectionTitle(stringResource(R.string.search_explore_genre), look, Modifier.staged(opening, 5), onAction = { allGenres = !allGenres })
            }
            item("genres", contentType = "grid") {
                if (genres.isEmpty()) SkeletonCards(150.dp, 96.dp)
                else LazyHorizontalGrid(
                    rows = GridCells.Fixed(2), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(204.dp).staged(opening, 5),
                ) {
                    items(genres.take(14), key = { "genre" + it.title }) { item -> CategoryTile(item, viewModel, 150.dp, 96.dp) { openCategory(navController, item) } }
                }
            }
            item("all_genres", contentType = "all") {
                AnimatedVisibility(allGenres, enter = expandVertically(tween(320)) + fadeIn(tween(320)), exit = shrinkVertically(tween(240)) + fadeOut(tween(200))) {
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        val card = cardWidth(maxWidth)
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            genres.drop(14).chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { item -> CategoryTile(item, viewModel, card, 84.dp) { openCategory(navController, item) } } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** the languages Explore by Language offers, each with its colour */
private val SearchLanguages = listOf(
    "punjabi" to 0xFFD9963F, "hindi" to 0xFFD9576B, "english" to 0xFF4F7FD9, "haryanvi" to 0xFF6FA35A,
    "bhojpuri" to 0xFFB86BD9, "tamil" to 0xFFD97A4F, "telugu" to 0xFF4FB5B0, "marathi" to 0xFFC9A24A,
)

/** a catalogue category: a cover from its own playlists under a wash of its colour, its name at the bottom */
@Composable
private fun CategoryTile(item: MoodAndGenres.Item, viewModel: MoodAndGenresViewModel, width: Dp, height: Dp, onClick: () -> Unit) {
    LaunchedEffect(item.endpoint.browseId, item.endpoint.params) { viewModel.requestCovers(item.endpoint.browseId, item.endpoint.params) }
    val cover = viewModel.covers[coverKey(item.endpoint.browseId, item.endpoint.params)]?.firstOrNull()
    com.etclabs.replay.design.CategoryCover(item.title, Color(item.stripeColor.toInt()), width = width, height = height, artwork = cover?.let { url -> {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    } }, onClick = onClick)
}

/** a catalogue mood REPLAY can make personal (Chill, Focus, Workout, Romance, Sad, Party…) opens the listener's own */
private fun openMood(navController: NavController, item: MoodAndGenres.Item) {
    val t = item.title.lowercase()
    val mood = when {
        "chill" in t || "relax" in t -> com.etclabs.replay.intel.Mood.Chill
        "focus" in t || "study" in t -> com.etclabs.replay.intel.Mood.Focus
        "workout" in t -> com.etclabs.replay.intel.Mood.Workout
        "energy" in t -> com.etclabs.replay.intel.Mood.Energy
        "romance" in t || "romantic" in t || "love" in t -> com.etclabs.replay.intel.Mood.Romantic
        "sad" in t || "heartbreak" in t -> com.etclabs.replay.intel.Mood.Sad
        "party" in t -> com.etclabs.replay.intel.Mood.Party
        "feel good" in t || "happy" in t -> com.etclabs.replay.intel.Mood.Happy
        "sleep" in t || "commute" in t -> com.etclabs.replay.intel.Mood.Relaxing
        "rain" in t -> com.etclabs.replay.intel.Mood.Rainy
        "night" in t -> com.etclabs.replay.intel.Mood.LateNight
        else -> null
    }
    if (mood != null) navController.navigate(com.mochyy.mochymusic.etc.intel.moodRoute(mood)) else openCategory(navController, item)
}

// ---- the opening sequence ------------------------------------------------------------------------------

/** how far stage [index] is through the opening, given the whole sequence's progress [p] (each stage 0.1 apart) */
private fun stage(p: Float, index: Int, length: Float = 0.4f): Float = ((p - index * 0.09f) / length).coerceIn(0f, 1f)

/** fades and lifts an element in as its stage of the opening comes, read in the draw phase so nothing recomposes */
private fun Modifier.staged(opening: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, index: Int, scaleFrom: Float = 1f): Modifier = graphicsLayer {
    val p = stage(opening.value, index)
    val eased = 1f - (1f - p) * (1f - p)
    alpha = eased
    translationY = (1f - eased) * 22.dp.toPx()
    if (scaleFrom != 1f) {
        val s = scaleFrom + (1f - scaleFrom) * eased
        scaleX = s
        scaleY = s
    }
}

// ---- pieces -----------------------------------------------------------------------------------------------

private fun cardWidth(max: Dp): Dp = ((max - 40.dp - 20.dp) / 3).coerceIn(96.dp, 150.dp)

private fun groupLike(groups: List<MoodAndGenres>, word: String) = groups.firstOrNull { it.title.lowercase().contains(word) }

// the preferred categories first (as the design lists them), then the rest in the catalogue's order
private fun pick(group: MoodAndGenres?, preferred: List<String>): List<MoodAndGenres.Item> {
    val items = group?.items.orEmpty()
    val first = preferred.mapNotNull { name -> items.firstOrNull { it.title.lowercase() == name } }
    return first + (items - first.toSet())
}

private fun openCategory(navController: NavController, item: MoodAndGenres.Item) {
    if (item.endpoint.browseId.startsWith(com.mochyy.mochymusic.viewmodels.SERVICE_CATEGORY_PREFIX)) {
        navController.navigate(searchRoute(com.mochyy.mochymusic.viewmodels.parseServiceCategoryQuery(item.endpoint.browseId, item.title)))
    } else {
        navController.navigate("genre/${item.endpoint.browseId}?params=${item.endpoint.params}")
    }
}

/** the large search field: a pill with a green edge, the search icon, the placeholder and the mic */
@Composable
private fun SearchPill(placeholder: String, onOpen: () -> Unit, onVoice: () -> Unit, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val edge by animateFloatAsState(if (pressed) 1f else 0.55f, tween(160), label = "pillEdge")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .drawBehind {
                // a faint green light under the field
                drawRoundRect(Brush.verticalGradient(listOf(Color.Transparent, Green.copy(alpha = 0.10f))), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            }
            .clip(RoundedCornerShape(50))
            .background(SearchColors.Field.copy(alpha = 0.85f))
            .border(1.5.dp, Green.copy(alpha = edge), RoundedCornerShape(50))
            .clickable(interactionSource = source, indication = null, onClick = onOpen)
            .padding(start = 20.dp, end = 8.dp),
    ) {
        Icon(painterResource(R.drawable.search_outline), null, tint = SearchColors.Primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(placeholder, color = SearchColors.Placeholder, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onVoice),
        ) {
            Icon(painterResource(R.drawable.mic), stringResource(R.string.search_voice), tint = SearchColors.Primary, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun SectionTitle(icon: Int, text: String, modifier: Modifier, onArrow: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 12.dp)) {
        Icon(painterResource(icon), null, tint = Green, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = SearchColors.Primary, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(36.dp).clip(CircleShape).background(SearchColors.TileHigh).border(1.dp, SearchColors.Edge, CircleShape).clickable(onClick = onArrow),
        ) {
            Icon(painterResource(R.drawable.arrow_forward), stringResource(R.string.etc_home_see_all), tint = SearchColors.Primary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun pressScale(): Pair<MutableInteractionSource, () -> Float> {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.62f, stiffness = 650f), label = "cardPress")
    return source to { scale.value }
}

/** an image card: the artwork filling it, darkened toward the bottom where the title sits, a thin light edge */
@Composable
private fun ImageCard(artwork: String?, tint: Color, title: String, width: Dp, height: Dp, motion: MotionLevel, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    val context = LocalContext.current
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.55f), SearchColors.Tile)))
            .clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        if (artwork != null) {
            val request = remember(artwork, motion) { ImageRequest.Builder(context).data(artwork).crossfade(if (motion == MotionLevel.Minimal) 0 else 260).build() }
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)))
        Text(
            title, color = Color.White, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
        )
    }
}

/** a catalogue mood or genre with the first cover of its own playlists, asked for once it's on screen */
@Composable
private fun CategoryCard(item: MoodAndGenres.Item, viewModel: MoodAndGenresViewModel, width: Dp, height: Dp, motion: MotionLevel, onClick: () -> Unit) {
    LaunchedEffect(item.endpoint.browseId, item.endpoint.params) { viewModel.requestCovers(item.endpoint.browseId, item.endpoint.params) }
    val cover = viewModel.covers[coverKey(item.endpoint.browseId, item.endpoint.params)]?.firstOrNull()
    ImageCard(cover, Color(item.stripeColor.toInt()), item.title, width, height, motion, onClick)
}

@Composable
private fun MoreCard(width: Dp, open: Boolean, onClick: () -> Unit) {
    val (source, scale) = pressScale()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(width, 104.dp)
            .graphicsLayer { scaleX = scale(); scaleY = scale() }
            .clip(RoundedCornerShape(18.dp))
            .background(SearchColors.TileHigh)
            .border(1.dp, SearchColors.Edge, RoundedCornerShape(18.dp))
            .clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        Icon(painterResource(if (open) R.drawable.close else R.drawable.more_horiz), null, tint = SearchColors.Primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(stringResource(if (open) R.string.search_fewer_genres else R.string.search_more_genres), color = SearchColors.Primary, fontSize = 13.sp, maxLines = 2)
    }
}

/** a moment: a taller card, with the catalogue's first playlist cover for it */
@Composable
private fun MomentCard(title: String, query: String, motion: MotionLevel, onClick: () -> Unit) {
    val cover by produceState<String?>(MomentCovers.cached(query), query) { value = MomentCovers.get(query) }
    ImageCard(cover, Color(0xFF1B4D3A), title, 140.dp, 178.dp, motion, onClick)
}

@Composable
private fun SkeletonCards(width: Dp, height: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
        repeat(3) { Box(Modifier.size(width, height).clip(RoundedCornerShape(18.dp)).background(SearchColors.Tile).border(1.dp, SearchColors.Edge.copy(alpha = 0.12f), RoundedCornerShape(18.dp))) }
    }
}

/** each moment's cover: the first catalogue playlist found for its words, looked up once and kept for the session */
private object MomentCovers {
    private val covers = mutableStateMapOf<String, String>()
    fun cached(query: String): String? = covers[query]
    suspend fun get(query: String): String? = covers[query] ?: withContext(Dispatchers.IO) {
        CatalogBackend.search(query, SearchFilter.FILTER_FEATURED_PLAYLIST).getOrNull()?.items
            ?.filterIsInstance<PlaylistItem>()?.firstNotNullOfOrNull { it.thumbnail }
            ?.also { covers[query] = it }
    }
}

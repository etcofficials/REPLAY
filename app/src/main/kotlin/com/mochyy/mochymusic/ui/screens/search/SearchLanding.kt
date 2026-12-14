// SearchLanding.kt
// ETC Labs: REPLAY's search landing page, after ETC Labs' emerald search design.

package com.mochyy.mochymusic.ui.screens.search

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
import com.mochyy.mochymusic.etc.art.LeafCluster
import com.mochyy.mochymusic.etc.art.LeafKind
import com.mochyy.mochymusic.etc.art.OrganicBackdrop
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

private val Green = Color(0xFF5EE3A1)
private val GreenDeep = Color(0xFF1FBF7A)

/** the ginkgo leaves at the top right of the search page, and a smaller sprig lower on the right edge */
private val HeaderLeaves = listOf(
    Leaf(0.83f, 0.30f, 74.dp, -38f, LeafKind.Ginkgo, Color(0xFF9BE7B0), Color(0xFF1E6B45), phase = 0.00f, sway = 5f),
    Leaf(0.90f, 0.42f, 58.dp, 12f, LeafKind.Ginkgo, Color(0xFF7FD69A), Color(0xFF175A3A), phase = 0.31f, sway = 6f),
    Leaf(0.72f, 0.40f, 52.dp, -70f, LeafKind.Ginkgo, Color(0xFF6CC98B), Color(0xFF134D32), phase = 0.58f, sway = 4f),
    Leaf(0.97f, 0.20f, 64.dp, -12f, LeafKind.Ginkgo, Color(0xFF8BDCA3), Color(0xFF1A6240), phase = 0.77f, sway = 5f),
)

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
    // the opening sequence, 0 → 1 over about a second, once per visit to this page
    val opening = remember { Animatable(if (entered || motion == MotionLevel.Minimal) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (opening.value < 1f) opening.animateTo(1f, tween(if (motion == MotionLevel.Full) 1_100 else 600, easing = FastOutSlowInEasing))
        onEntered()
    }
    val density = LocalDensity.current
    // the leaves belong to the header: they fade out over the first 220 dp of scrolling
    val leafAlpha by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 0f
            else 1f - (listState.firstVisibleItemScrollOffset / with(density) { 220.dp.toPx() }).coerceIn(0f, 1f)
        }
    }

    val groups = sections.orEmpty()
    val moods = remember(groups) { pick(groupLike(groups, "mood") ?: groups.getOrNull(1), PreferredMoods) }
    val genres = remember(groups) { pick(groupLike(groups, "genre") ?: groups.getOrNull(2), PreferredGenres) }
    var allGenres by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        // the page: deep emerald with soft organic bands and a green light from the top right, fading in first
        OrganicBackdrop(
            base = SearchColors.page(false),
            bands = listOf(Color(0xFF0C2A1E), Color(0xFF0A2219), Color(0xFF081B14)),
            light = Green.copy(alpha = 0.16f),
            lightAt = Offset(0.9f, 0.02f),
            modifier = Modifier.graphicsLayer { alpha = stage(opening.value, 0, 0.25f) },
        )
        LeafCluster(
            HeaderLeaves,
            Modifier
                .fillMaxWidth()
                .height(top + 230.dp)
                .graphicsLayer {
                    val p = stage(opening.value, 1, 0.45f)
                    translationX = (1f - p) * 30.dp.toPx()
                    translationY = (1f - p) * -20.dp.toPx()
                },
            alpha = { leafAlpha * stage(opening.value, 1, 0.45f) },
        )

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = top + 12.dp, bottom = bottom + 28.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item("brand", contentType = "brand") {
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).staged(opening, 1)) {
                    ReplayWordmark(Modifier.align(Alignment.Center).height(22.dp), lit = Green)
                    AsyncImage(
                        model = profilePicture?.let { if (it.contains("://")) it else "file://$it" },
                        contentDescription = stringResource(R.string.etc_home_profile),
                        contentScale = ContentScale.Crop,
                        placeholder = painterResource(R.drawable.person),
                        error = painterResource(R.drawable.person),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(46.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, Green.copy(alpha = 0.7f), CircleShape)
                            .clickable(onClick = onProfile),
                    )
                }
            }
            item("heading", contentType = "heading") {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp).staged(opening, 2)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(width = 5.dp, height = 40.dp).clip(RoundedCornerShape(3.dp)).background(Green))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.search), color = SearchColors.Primary, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(stringResource(R.string.search_landing_subtitle), color = SearchColors.Secondary, fontSize = 16.sp, modifier = Modifier.padding(start = 17.dp, top = 6.dp))
                }
            }
            item("field", contentType = "field") {
                SearchPill(placeholder, onOpenField, onVoice, Modifier.padding(horizontal = 20.dp, vertical = 22.dp).staged(opening, 3, scaleFrom = 0.96f))
            }

            // Explore by Mood
            item("moods_h", contentType = "header") {
                SectionTitle(R.drawable.music_note, stringResource(R.string.search_explore_mood), Modifier.staged(opening, 4)) { navController.navigate(MoodsRoute) }
            }
            item("moods", contentType = "row") {
                BoxWithConstraints(Modifier.fillMaxWidth().staged(opening, 4)) {
                    val card = cardWidth(maxWidth)
                    if (moods.isEmpty()) SkeletonCards(card, 104.dp)
                    else LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(moods, key = { "mood" + it.title }) { item ->
                            CategoryCard(item, viewModel, card, 104.dp, motion) { openCategory(navController, item) }
                        }
                    }
                }
            }

            // Explore by Genre: two rows across, More Genres at the end opens every genre below
            item("genres_h", contentType = "header") {
                SectionTitle(R.drawable.graphic_eq, stringResource(R.string.search_explore_genre), Modifier.staged(opening, 5)) { allGenres = !allGenres }
            }
            item("genres", contentType = "grid") {
                BoxWithConstraints(Modifier.fillMaxWidth().staged(opening, 5)) {
                    val card = cardWidth(maxWidth)
                    if (genres.isEmpty()) SkeletonCards(card, 104.dp)
                    else LazyHorizontalGrid(
                        rows = GridCells.Fixed(2),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.height(218.dp),
                    ) {
                        items(genres.take(11), key = { "genre" + it.title }) { item ->
                            CategoryCard(item, viewModel, card, 104.dp, motion) { openCategory(navController, item) }
                        }
                        item("more") { MoreCard(card, allGenres) { allGenres = !allGenres } }
                    }
                }
            }
            item("all_genres", contentType = "all") {
                AnimatedVisibility(allGenres, enter = expandVertically(tween(320)) + fadeIn(tween(320)), exit = shrinkVertically(tween(240)) + fadeOut(tween(200))) {
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        val card = cardWidth(maxWidth)
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            genres.drop(11).chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { item -> CategoryCard(item, viewModel, card, 88.dp, motion) { openCategory(navController, item) } }
                                }
                            }
                        }
                    }
                }
            }

            // Moods & Moments: taller cards for the times of day and situations, each a REPLAY Intelligence mix
            item("moments_h", contentType = "header") {
                SectionTitle(R.drawable.queue_music, stringResource(R.string.search_moods_moments), Modifier.staged(opening, 6)) { navController.navigate(MoodsRoute) }
            }
            item("moments", contentType = "row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.staged(opening, 6),
                ) {
                    items(Moments, key = { "moment" + it.query }) { moment ->
                        MomentCard(stringResource(moment.label), moment.query, motion) { navController.navigate(mixRoute(MixKind.Query, moment.query)) }
                    }
                }
            }
        }
    }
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

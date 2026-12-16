// ReplayUpNext.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.models.QueueItemData
import com.mochyy.mochymusic.ui.player.styles.StyleActions
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

internal val UpNextHeight = 78.dp
private val Bump = 14.dp
private val HeaderHeight = 58.dp
private val Ink = Color(0xFFF4F1F8)
private val InkSoft = Color(0xFFF4F1F8).copy(alpha = 0.72f)

/**
 * The glass Up Next panel. Compact, it sits at the foot of the player with the next song, a button that plays it now
 * and the arrow to the full queue page. Drag it up (or tap it) and it grows into the queue itself, right there in the
 * player: the song playing highlighted, everything after it scrolling under it with its artwork, title and artist,
 * any of it played with a tap, and reordered by its handle (Mochy's own queue move, shuffle order included). Drag it
 * down, pull down at the top of the list, or press back to fold it away again.
 */
@Composable
internal fun ReplayUpNext(
    palette: () -> ReplayPalette,
    actions: StyleActions,
    fullHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val connection = LocalPlayerConnection.current
    val queue = connection?.uiState?.queueState?.collectAsState()?.value
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // 0 folded, 1 open; moved by the finger, then sprung to whichever end it's nearer or flung towards
    val progress = remember { mutableFloatStateOf(0f) }
    val compactPx = with(density) { UpNextHeight.toPx() }
    val fullPx = with(density) { fullHeight.toPx() }.coerceAtLeast(compactPx + 1f)
    val range = fullPx - compactPx
    var settling by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun settle(velocity: Float) {
        val now = progress.floatValue
        val target = when {
            velocity < -700f -> 1f
            velocity > 700f -> 0f
            else -> if (now > 0.5f) 1f else 0f
        }
        settling?.cancel()
        settling = scope.launch {
            animate(now, target, initialVelocity = -velocity / range, animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                progress.floatValue = value
            }
        }
    }
    val dragState = rememberDraggableState { delta -> progress.floatValue = (progress.floatValue - delta / range).coerceIn(0f, 1f) }
    val listShown by remember { derivedStateOf { progress.floatValue > 0.01f } }
    val open by remember { derivedStateOf { progress.floatValue > 0.5f } }
    BackHandler(enabled = open) { settle(800f) }

    val current = queue?.items?.getOrNull(queue.currentIndex)
    val upcoming = remember(queue) {
        if (queue == null || queue.currentIndex < 0) emptyList() else queue.items.drop(queue.currentIndex + 1)
    }
    val next = upcoming.firstOrNull()
    val shape = remember(density) { NotchedPanelShape(with(density) { 26.dp.toPx() }, with(density) { Bump.toPx() }) }
    val toggleLabel = stringResource(if (open) R.string.etc_up_next_collapse else R.string.etc_up_next_expand)

    Column(
        modifier = modifier
            .fillMaxWidth()
            // the height follows the finger in layout alone, so dragging recomposes nothing
            .layout { measurable, constraints ->
                val h = (compactPx + range * progress.floatValue).toInt().coerceAtMost(constraints.maxHeight)
                val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                layout(placeable.width, h) { placeable.place(0, 0) }
            }
            .clip(shape)
            .drawBehind {
                val p = palette()
                val open01 = progress.floatValue
                drawRect(Color(0xFF0C0B11).copy(alpha = 0.5f + 0.4f * open01))
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.1f), Color.White.copy(alpha = 0.03f))))
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, p.secondary.copy(alpha = 0.12f))))
                // the handle on the panel's raised middle
                val hw = 34.dp.toPx()
                drawLine(
                    Color.White.copy(alpha = 0.5f),
                    Offset(size.width / 2f - hw / 2f, Bump.toPx() * 0.62f),
                    Offset(size.width / 2f + hw / 2f, Bump.toPx() * 0.62f),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.06f))), shape),
    ) {
        // the raised tab and the header: drag either up or down, or tap to open and close
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    // a grab mid-spring takes over from the spring
                    onDragStarted = { settling?.cancel() },
                    onDragStopped = { velocity -> settle(velocity) },
                ),
        ) {
            Spacer(Modifier.fillMaxWidth().height(Bump + 6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().height(HeaderHeight).padding(start = 18.dp, end = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(indication = null, interactionSource = null) { settle(if (open) 800f else -800f) }
                        .semantics {
                            contentDescription = toggleLabel
                            role = Role.Button
                        },
                ) {
                    Image(
                        painter = painterResource(R.drawable.queue_music),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Ink),
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(stringResource(R.string.etc_up_next), color = Ink, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                        Text(
                            text = when {
                                next != null -> listOf(next.title, next.artist).filter { it.isNotBlank() }.joinToString(" · ")
                                queue != null && queue.items.isNotEmpty() -> stringResource(R.string.etc_up_next_empty)
                                else -> stringResource(R.string.etc_up_next_from_queue)
                            },
                            color = InkSoft,
                            style = TextStyle(fontSize = 13.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (next != null) {
                    UpNextCircle(R.drawable.play, stringResource(R.string.etc_up_next_play)) { connection?.seekToNext() }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(indication = null, interactionSource = null) { actions.onQueue?.invoke() },
                ) {
                    Image(
                        painter = painterResource(R.drawable.chevron_right_px),
                        contentDescription = stringResource(R.string.etc_up_next_open),
                        colorFilter = ColorFilter.tint(Ink),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (listShown && connection != null) {
            // REPLAY Intelligence's feedback on the song playing, where the queue it shapes is
            com.mochyy.mochymusic.etc.intel.FeedbackChips(
                item = connection.player.currentMediaItem,
                onChangeMood = { actions.onOpenRoute(com.mochyy.mochymusic.etc.intel.MoodsRoute) },
                modifier = Modifier
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 6.dp)
                    .graphicsLayer { alpha = ((progress.floatValue - 0.1f) / 0.4f).coerceIn(0f, 1f) },
            )
            // recommendations for the song playing, looked up only while the panel is open and again only when the song changes
            val seed = remember(current?.uid) { connection.player.currentMediaItem }
            val recs by rememberRecommendations(seed, open)
            val (likedIds, onLike) = rememberLikes()
            val queuedIds = remember(current?.uid, upcoming) { (listOfNotNull(current) + upcoming).map { it.mediaId }.toSet() }
            QueueList(
                current = current,
                upcoming = upcoming,
                recs = recs,
                connection = connection,
                likedIds = likedIds.value,
                queuedIds = queuedIds,
                onLike = onLike,
                onOpenArtist = { id -> actions.onOpenRoute("artist/$id") },
                palette = palette,
                progress = { progress.floatValue },
                onPull = { delta -> progress.floatValue = (progress.floatValue - delta / range).coerceIn(0f, 1f) },
                onRelease = ::settle,
                onPlay = { item -> connection.playQueueItem(item.uid) },
                onPlayCurrent = { connection.togglePlayPause() },
                onMove = { uid, afterUid ->
                    haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    connection.moveQueueItem(uid, afterUid)
                },
                onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
            )
        }
    }
}

// the queue inside the open panel: the song playing first and highlighted, then what's next, reorderable; pulling
// down past its top folds the panel, and pushing up while it's half open opens it before the list scrolls
@Composable
private fun QueueList(
    current: QueueItemData?,
    upcoming: List<QueueItemData>,
    recs: RecState,
    connection: com.mochyy.mochymusic.playback.PlayerConnection?,
    likedIds: Set<String>,
    queuedIds: Set<String>,
    onLike: (androidx.media3.common.MediaItem) -> Unit,
    onOpenArtist: (String) -> Unit,
    palette: () -> ReplayPalette,
    progress: () -> Float,
    onPull: (Float) -> Unit,
    onRelease: (Float) -> Unit,
    onPlay: (QueueItemData) -> Unit,
    onPlayCurrent: () -> Unit,
    onMove: (uid: Int, afterUid: Int) -> Unit,
    onDragStart: () -> Unit,
) {
    val listState = rememberLazyListState()
    // the order shown while a song is dragged; the player's own order again once it has taken the move
    var local by remember { mutableStateOf<List<QueueItemData>?>(null) }
    LaunchedEffect(upcoming) { local = null }
    val rows = local ?: upcoming
    val reorderState = rememberReorderableLazyListState(lazyListState = listState) { from, to ->
        val list = (local ?: upcoming).toMutableList()
        val fromIndex = list.indexOfFirst { it.uid == from.key }
        val toIndex = list.indexOfFirst { it.uid == to.key }
        if (fromIndex < 0 || toIndex < 0) return@rememberReorderableLazyListState
        list.add(toIndex, list.removeAt(fromIndex))
        local = list
    }
    fun commit(uid: Int) {
        val list = local ?: return
        val index = list.indexOfFirst { it.uid == uid }
        if (index < 0) return
        val after = if (index == 0) current?.uid else list[index - 1].uid
        val before = upcoming.indexOfFirst { it.uid == uid }.let { if (it <= 0) current?.uid else upcoming[it - 1].uid }
        if (after == null || after == before) {
            local = null
            return
        }
        onMove(uid, after)
    }

    val pull = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // half open and pushed up: open it first
                if (available.y < 0f && progress() < 1f && source == NestedScrollSource.UserInput) {
                    onPull(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // at the top and pulled down: fold it
                if (available.y > 0f && source == NestedScrollSource.UserInput) {
                    onPull(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (progress() < 1f) {
                    onRelease(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = ((progress() - 0.05f) / 0.45f).coerceIn(0f, 1f) }
            .nestedScroll(pull),
    ) {
        if (current != null) {
            item(key = "current") {
                QueueRow(item = current, palette = palette, playing = true, onClick = onPlayCurrent, handle = null)
            }
        }
        recommendationItems(recs, connection, Ink, InkSoft, palette().accent, likedIds, queuedIds, onLike, onOpenArtist)
        items(rows, key = { it.uid }) { item ->
            ReorderableItem(reorderState, key = item.uid) { dragging ->
                QueueRow(
                    item = item,
                    palette = palette,
                    playing = false,
                    dragging = dragging,
                    onClick = { onPlay(item) },
                    handle = {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .draggableHandle(
                                    onDragStarted = { onDragStart() },
                                    onDragStopped = { commit(item.uid) },
                                ),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.queue_drag_handle),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(InkSoft),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItemData,
    palette: () -> ReplayPalette,
    playing: Boolean,
    onClick: () -> Unit,
    handle: (@Composable () -> Unit)?,
    dragging: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(16.dp))
            .drawBehind {
                val p = palette()
                when {
                    playing -> {
                        drawRect(Brush.horizontalGradient(listOf(p.primary.copy(alpha = 0.3f), p.secondary.copy(alpha = 0.12f))))
                    }
                    dragging -> drawRect(Color.White.copy(alpha = 0.12f))
                }
            }
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = if (handle == null) 12.dp else 0.dp),
    ) {
        AsyncImage(
            model = item.artworkUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                color = Ink,
                style = TextStyle(fontSize = 15.sp, fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(item.artist, color = InkSoft, style = TextStyle(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (playing) {
            Spacer(
                Modifier
                    .size(16.dp)
                    .drawBehind {
                        val p = palette()
                        val bw = size.width / 7f
                        val heights = floatArrayOf(0.5f, 1f, 0.7f, 0.85f)
                        for (i in heights.indices) {
                            val h = size.height * heights[i]
                            val x = bw * (1 + i * 2) - bw / 2f
                            drawLine(p.accent, Offset(x, (size.height - h) / 2f), Offset(x, (size.height + h) / 2f), strokeWidth = bw, cap = StrokeCap.Round)
                        }
                    },
            )
        } else if (item.duration > 0L) {
            Text(makeTimeString(item.duration), color = InkSoft, style = TextStyle(fontSize = 12.sp))
        }
        handle?.invoke()
    }
}

@Composable
private fun UpNextCircle(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .padding(2.dp)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.05f))))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(Ink),
            modifier = Modifier.size(19.dp),
        )
    }
}

// a rounded panel whose top edge rises in the middle into a soft raised tab, the design's Up Next shape
private class NotchedPanelShape(private val radius: Float, private val bump: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val r = radius.coerceAtMost(h / 2f)
        val top = bump
        val cx = w / 2f
        val half = (w * 0.2f).coerceAtLeast(bump * 3f)
        val ease = bump * 2.2f
        val path = Path().apply {
            moveTo(0f, top + r)
            quadraticTo(0f, top, r, top)
            lineTo(cx - half - ease, top)
            cubicTo(cx - half - ease * 0.35f, top, cx - half - ease * 0.25f, 0f, cx - half + ease * 0.3f, 0f)
            lineTo(cx + half - ease * 0.3f, 0f)
            cubicTo(cx + half + ease * 0.25f, 0f, cx + half + ease * 0.35f, top, cx + half + ease, top)
            lineTo(w - r, top)
            quadraticTo(w, top, w, top + r)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            close()
        }
        return Outline.Generic(path)
    }
}

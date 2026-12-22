// PlayerBar.kt
// REPLAY for Windows (ETC Labs). The persistent player along the bottom, and the right panel with the queue or the
// synced lyrics.

package com.etclabs.replay.desktop.ui

import androidx.compose.foundation.lazy.items

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.media.LyricLine
import com.etclabs.replay.desktop.media.Lyrics
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.media.RepeatMode
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch

@Composable
fun PlayerBar(state: AppState) {
    val t = LocalTokens.current
    val queue by Player.queue.collectAsState()
    val index by Player.index.collectAsState()
    val playing by Player.playing.collectAsState()
    val buffering by Player.buffering.collectAsState()
    val shuffle by Player.shuffle.collectAsState()
    val repeat by Player.repeat.collectAsState()
    val volume by Player.volume.collectAsState()
    val error by Player.error.collectAsState()
    val liked by Library.liked.collectAsState()
    val scope = rememberCoroutineScope()
    val song = queue.getOrNull(index)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(88.dp).background(t.player).padding(horizontal = 18.dp),
    ) {
        // now playing
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(320.dp)) {
            // REPLAY 2.0: the artwork opens Now Playing, the title the song's details
            // the cover opens Now Playing (and cross-fades when the song changes); the title opens the song's page
            androidx.compose.animation.Crossfade(song?.thumbnail, animationSpec = tween(450), label = "barCover") { art ->
                NetImage(art, Modifier.size(58.dp).hoverLift(1.05f).pointerHoverIcon(PointerIcon.Hand).clickable(enabled = song != null) { state.go(Page.NowPlaying) }, RoundedCornerShape(12.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (song != null) { BarsPlaying(playing, t.accent, Modifier.size(14.dp)); Spacer(Modifier.width(6.dp)) }
                    Text(song?.title ?: "Nothing playing", color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(enabled = song != null) { song?.let { SongDetails.open(it) } })
                }
                Text(error ?: song?.artist ?: "Pick a song to start", color = if (error != null) t.accent else t.inkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(enabled = song != null && error == null) { song?.artists?.firstOrNull()?.second?.let { a -> state.openArtist = a; state.go(Page.Artist) } })
            }
            if (song != null) {
                val isLiked = liked.any { it.id == song.id }
                IconButtonText(if (isLiked) "♥" else "♡", if (isLiked) "Remove from Liked Songs" else "Add to Liked Songs", active = isLiked) { scope.launch { Library.setLiked(song, !isLiked) } }
            }
        }
        // transport and progress
        Column(Modifier.weight(1f).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButtonText("⤨", "Shuffle (Ctrl+S)", active = shuffle) { Player.setShuffle(!shuffle) }
                IconButtonText("⏮", "Previous (Ctrl+←)") { Player.previous() }
                PlayButton(playing, buffering, 44.dp)
                IconButtonText("⏭", "Next (Ctrl+→)") { Player.next() }
                IconButtonText(if (repeat == RepeatMode.ONE) "🔂" else "🔁", "Repeat (Ctrl+R): ${repeat.name.lowercase()}", active = repeat != RepeatMode.OFF) { Player.cycleRepeat() }
            }
            Progress(song?.duration ?: 0)
        }
        // queue, lyrics, volume
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(300.dp), horizontalArrangement = Arrangement.End) {
            IconButtonText("☰", "Queue (Ctrl+Q)", active = state.panel == Panel.Queue) { state.togglePanel(Panel.Queue) }
            IconButtonText("❝", "Lyrics (Ctrl+L)", active = state.page == Page.Lyrics) { if (state.page == Page.Lyrics) state.goBack() else state.go(Page.Lyrics) }
            IconButtonText("⛶", "Now Playing", active = state.page == Page.NowPlaying) { if (state.page == Page.NowPlaying) state.goBack() else state.go(Page.NowPlaying) }
            Spacer(Modifier.width(8.dp))
            Icon(if (volume < 0.01f) ReplayIcons.muted else ReplayIcons.volume, contentDescription = "Volume", tint = t.inkSoft, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            VolumeBar(volume, Modifier.width(120.dp))
        }
    }
}

@Composable
internal fun Progress(durationSec: Int) {
    val t = LocalTokens.current
    val pos by remember { Player.shownPositionMs }.collectAsState(Player.positionMs.value)
    val total = (durationSec * 1000L).coerceAtLeast(1L)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(timeText(pos), color = t.inkSoft, fontSize = 11.sp, modifier = Modifier.width(44.dp))
        Slider((pos.toFloat() / total).coerceIn(0f, 1f), Modifier.weight(1f)) { f -> if (durationSec > 0) Player.seekTo((f * total).toLong()) }
        Text(if (durationSec > 0) timeText(total) else "", color = t.inkSoft, fontSize = 11.sp, modifier = Modifier.width(44.dp).padding(start = 8.dp))
    }
}

/** the volume, as a slider */
@Composable
internal fun VolumeBar(volume: Float, modifier: Modifier) = Slider(volume, modifier) { Player.setVolume(it) }

/** a thin slider drawn in the theme's colours; it thickens under the pointer; clicking or dragging sets it */
@Composable
private fun Slider(value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val t = LocalTokens.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val thick by androidx.compose.animation.core.animateFloatAsState(if (hovered || dragging != null) 1f else 0f, tween(160), label = "sliderHover")
    // REPLAY 2.0 seek bar fix: the gesture handlers live as long as the slider, so they must always call the newest
    // onChange; they kept the first song's one and seeked by that song's length on every later song
    val change by androidx.compose.runtime.rememberUpdatedState(onChange)
    val shown = dragging ?: value
    Box(
        modifier.height(18.dp).hoverable(hover).pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    // the thumb follows the pointer from the first moment, and only letting go seeks (one request, not one per move)
                    onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { dragging?.let(change); dragging = null },
                    onDragCancel = { dragging = null },
                    onHorizontalDrag = { c, _ -> dragging = (c.position.x / size.width).coerceIn(0f, 1f) },
                )
            }
            .drawBehind {
                val y = size.height / 2
                val w = (3f + 2f * thick).dp.toPx()
                drawLine(t.progressTrack, Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
                drawLine(t.accent, Offset(0f, y), Offset(size.width * shown, y), w, StrokeCap.Round)
                drawCircle(t.ink, (3.5f + 3f * thick).dp.toPx(), Offset(size.width * shown, y))
            },
    )
}

@Composable
fun RightPanel(state: AppState) {
    val t = LocalTokens.current
    // REPLAY 2.0: the lyrics sit on the playing song's living colours (kept soft so the words stay easy to read)
    Box(Modifier.width(340.dp).fillMaxHeight().background(t.surface)) {
    if (state.panel == Panel.Lyrics) com.etclabs.replay.desktop.theme.SongAmbience(Modifier.matchParentSize(), strength = 1.3f)
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (state.panel == Panel.Lyrics) "Lyrics" else "Queue", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButtonText("✕", "Close (Esc)", size = 30.dp) { state.panel = null }
        }
        Spacer(Modifier.height(10.dp))
        if (state.panel == Panel.Lyrics) LyricsPanel() else QueuePanel()
    }
    }
}

@Composable
internal fun QueuePanel() {
    // REPLAY 2.0 Up Next: what's playing, then what comes next in the order it will play, each part labelled: the
    // songs you added (they always come first), the rest of the playlist, section or song radio, then autoplay
    val t = LocalTokens.current
    val queue by Player.queue.collectAsState()
    val index by Player.index.collectAsState()
    val manual by Player.manual.collectAsState()
    val auto by Player.auto.collectAsState()
    val context by Player.context.collectAsState()
    if (queue.isEmpty()) { EmptyNote("Nothing is playing. Pick a song and what comes next shows here."); return }
    val upcoming = queue.withIndex().drop(index + 1)
    val parts = listOf(
        "Added by you" to upcoming.filter { it.value.id in manual },
        (context?.let { "Next from $it" } ?: "Next") to upcoming.filter { it.value.id !in manual && it.value.id !in auto },
        (context?.takeIf { it.startsWith("Songs like") } ?: "Autoplay · songs that fit") to upcoming.filter { it.value.id in auto && it.value.id !in manual },
    ).filter { it.second.isNotEmpty() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Text("NOW PLAYING", color = t.inkSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (upcoming.isNotEmpty()) Text("Clear", color = t.accent, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { Player.clearUpNext() }.padding(6.dp))
            }
        }
        queue.getOrNull(index)?.let { s -> item("now") { QueueRow(s, index, true, queue.lastIndex) } }
        parts.forEach { (label, songs) ->
            item("h$label") { Text(label.uppercase(), color = t.inkSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) }
            items(songs, key = { "q${it.index}-${it.value.id}" }) { (i, s) -> QueueRow(s, i, false, queue.lastIndex) }
        }
        if (index > 0) {
            item("hp") { Text("PLAYED BEFORE", color = t.inkSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) }
            items(queue.take(index).withIndex().toList().takeLast(10).reversed(), key = { "p${it.index}-${it.value.id}" }) { (i, s) -> QueueRow(s, i, false, queue.lastIndex, faded = true) }
        }
    }
}

@Composable
private fun QueueRow(s: com.etclabs.replay.desktop.data.Song, i: Int, on: Boolean, last: Int, faded: Boolean = false) {
    val t = LocalTokens.current
    androidx.compose.foundation.ContextMenuArea(items = {
        listOfNotNull(
            if (!on) androidx.compose.foundation.ContextMenuItem("Play now") { Player.playAt(i) } else null,
            androidx.compose.foundation.ContextMenuItem("Song details") { SongDetails.open(s) },
            if (i > 0 && !on) androidx.compose.foundation.ContextMenuItem("Move up") { Player.moveInQueue(i, i - 1) } else null,
            if (i < last && !on) androidx.compose.foundation.ContextMenuItem("Move down") { Player.moveInQueue(i, i + 1) } else null,
            if (!on) androidx.compose.foundation.ContextMenuItem("Remove from queue") { Player.removeFromQueue(i) } else null,
        )
    }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) t.elevated else t.surface)
                .clickable { if (!on) Player.playAt(i) }.padding(8.dp).graphicsLayer { alpha = if (faded) 0.6f else 1f },
        ) {
            NetImage(s.thumbnail, Modifier.size(40.dp), RoundedCornerShape(8.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, color = if (on) t.accent else t.ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artist, color = t.inkSoft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun LyricsPanel() {
    val t = LocalTokens.current
    val queue by Player.queue.collectAsState()
    val index by Player.index.collectAsState()
    val song = queue.getOrNull(index)
    var lines by remember(song?.id) { mutableStateOf<List<LyricLine>?>(null) }
    var loaded by remember(song?.id) { mutableStateOf(false) }
    LaunchedEffect(song?.id) { lines = song?.let { Lyrics.synced(it) }; loaded = true }
    val pos by Player.positionMs.collectAsState()
    val current by remember(lines) { derivedStateOf { lines?.indexOfLast { it.timeMs <= pos } ?: -1 } }
    val list = rememberLazyListState()
    var manualUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) manualUntil = System.currentTimeMillis() + 4_000 }
    LaunchedEffect(current) { if (current >= 0 && System.currentTimeMillis() > manualUntil) list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
    when {
        song == null -> EmptyNote("Play a song to see its lyrics.")
        !loaded -> Text("Looking for lyrics…", color = t.inkSoft, fontSize = 13.sp)
        lines == null -> EmptyNote("No synced lyrics for this song yet.")
        else -> LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(lines!!) { i, l ->
                val color by animateColorAsState(if (i == current) t.accent else if (i < current) t.inkSoft.copy(alpha = 0.6f) else t.ink.copy(alpha = 0.75f), tween(300), label = "lyric")
                Text(
                    l.text, color = color, fontSize = if (i == current) 19.sp else 16.sp, fontWeight = if (i == current) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { Player.seekTo(l.timeMs) },
                )
            }
        }
    }
}

/** three small bars rising and falling while a song plays, on the scenes' 15-a-second step grid (still when paused) */
@Composable
internal fun BarsPlaying(playing: Boolean, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val clock = com.etclabs.replay.design.rememberSceneClock(playing, periodMs = 1_100, fps = 15)
    androidx.compose.foundation.Canvas(modifier.graphicsLayer()) {
        val t = clock.value * 2f * Math.PI.toFloat()
        val bw = size.width / 5f
        for (i in 0..2) {
            val h = size.height * (0.35f + 0.6f * ((kotlin.math.sin(t + i * 2.1f) + 1f) / 2f).let { if (playing) it else 0.3f })
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(i * 2 * bw, size.height - h), androidx.compose.ui.geometry.Size(bw, h), androidx.compose.ui.geometry.CornerRadius(bw / 2))
        }
    }
}

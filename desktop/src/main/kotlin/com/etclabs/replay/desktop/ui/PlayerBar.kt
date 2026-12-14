// PlayerBar.kt
// REPLAY for Windows (ETC Labs). The persistent player along the bottom, and the right panel with the queue or the
// synced lyrics.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
            NetImage(song?.thumbnail, Modifier.size(58.dp), RoundedCornerShape(10.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song?.title ?: "Nothing playing", color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(error ?: song?.artist ?: "Pick a song to start", color = if (error != null) t.accent else t.inkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(t.accent).pointerHoverIcon(PointerIcon.Hand).clickable { Player.toggle() },
                ) {
                    if (buffering) Text("…", color = t.onAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    else Icon(if (playing) ReplayIcons.pause else ReplayIcons.play, contentDescription = if (playing) "Pause" else "Play", tint = t.onAccent, modifier = Modifier.size(26.dp))
                }
                IconButtonText("⏭", "Next (Ctrl+→)") { Player.next() }
                IconButtonText(if (repeat == RepeatMode.ONE) "🔂" else "🔁", "Repeat (Ctrl+R): ${repeat.name.lowercase()}", active = repeat != RepeatMode.OFF) { Player.cycleRepeat() }
            }
            Progress(song?.duration ?: 0)
        }
        // queue, lyrics, volume
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(300.dp), horizontalArrangement = Arrangement.End) {
            IconButtonText("☰", "Queue (Ctrl+Q)", active = state.panel == Panel.Queue) { state.togglePanel(Panel.Queue) }
            IconButtonText("❝", "Lyrics (Ctrl+L)", active = state.panel == Panel.Lyrics) { state.togglePanel(Panel.Lyrics) }
            Spacer(Modifier.width(8.dp))
            Icon(if (volume < 0.01f) ReplayIcons.muted else ReplayIcons.volume, contentDescription = "Volume", tint = t.inkSoft, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Slider(volume, Modifier.width(120.dp)) { Player.setVolume(it) }
        }
    }
}

@Composable
private fun Progress(durationSec: Int) {
    val t = LocalTokens.current
    val pos by Player.positionMs.collectAsState()
    val total = (durationSec * 1000L).coerceAtLeast(1L)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(timeText(pos), color = t.inkSoft, fontSize = 11.sp, modifier = Modifier.width(44.dp))
        Slider((pos.toFloat() / total).coerceIn(0f, 1f), Modifier.weight(1f)) { f -> if (durationSec > 0) Player.seekTo((f * total).toLong()) }
        Text(if (durationSec > 0) timeText(total) else "", color = t.inkSoft, fontSize = 11.sp, modifier = Modifier.width(44.dp).padding(start = 8.dp))
    }
}

/** a thin slider drawn in the theme's colours; clicking or dragging sets it */
@Composable
private fun Slider(value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val t = LocalTokens.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: value
    Box(
        modifier.height(18.dp).pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) { detectTapGestures { onChange((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { dragging?.let(onChange); dragging = null },
                    onHorizontalDrag = { change, _ -> dragging = (change.position.x / size.width).coerceIn(0f, 1f) },
                )
            }
            .drawBehind {
                val y = size.height / 2
                drawLine(t.progressTrack, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
                drawLine(t.accent, Offset(0f, y), Offset(size.width * shown, y), 4.dp.toPx(), StrokeCap.Round)
                drawCircle(t.ink, 5.dp.toPx(), Offset(size.width * shown, y))
            },
    )
}

@Composable
fun RightPanel(state: AppState) {
    val t = LocalTokens.current
    Column(Modifier.width(340.dp).fillMaxHeight().background(t.surface).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (state.panel == Panel.Lyrics) "Lyrics" else "Queue", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButtonText("✕", "Close (Esc)", size = 30.dp) { state.panel = null }
        }
        Spacer(Modifier.height(10.dp))
        if (state.panel == Panel.Lyrics) LyricsPanel() else QueuePanel()
    }
}

@Composable
private fun QueuePanel() {
    val t = LocalTokens.current
    val queue by Player.queue.collectAsState()
    val index by Player.index.collectAsState()
    if (queue.isEmpty()) { EmptyNote("The queue is empty."); return }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(queue, key = { i, s -> "$i-${s.id}" }) { i, s ->
            val on = i == index
            androidx.compose.foundation.ContextMenuArea(items = {
                listOfNotNull(
                    if (i > 0) androidx.compose.foundation.ContextMenuItem("Move up") { Player.moveInQueue(i, i - 1) } else null,
                    if (i < queue.lastIndex) androidx.compose.foundation.ContextMenuItem("Move down") { Player.moveInQueue(i, i + 1) } else null,
                    if (!on) androidx.compose.foundation.ContextMenuItem("Remove from queue") { Player.removeFromQueue(i) } else null,
                )
            }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) t.elevated else t.surface).clickable { Player.play(queue, i) }.padding(8.dp),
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
    }
}

@Composable
private fun LyricsPanel() {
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

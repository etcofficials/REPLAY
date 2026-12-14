// Common.kt
// REPLAY for Windows (ETC Labs). Shared pieces: artwork loading with a small memory cache, the REPLAY wordmark, the
// Blend mark, and the buttons, cards and rows every page uses.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Image
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Cloud
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.theme.BlendCoral
import com.etclabs.replay.desktop.theme.BlendTeal
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** artwork from the web, decoded off the UI thread and kept in a small LRU cache (about 120 images) */
object Images {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 120
    }

    fun cached(url: String): ImageBitmap? = synchronized(cache) { cache[url] }

    suspend fun load(url: String): ImageBitmap? = cached(url) ?: withContext(Dispatchers.IO) {
        runCatching {
            Cloud.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val bytes = r.body!!.bytes()
                org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
            }
        }.getOrNull()?.also { synchronized(cache) { cache[url] = it } }
    }
}

@Composable
fun NetImage(url: String?, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp)) {
    val t = LocalTokens.current
    var bitmap by remember(url) { mutableStateOf(url?.let { Images.cached(it) }) }
    LaunchedEffect(url) { if (bitmap == null && url != null) bitmap = Images.load(url) }
    val alpha by animateFloatAsState(if (bitmap != null) 1f else 0f, tween(220), label = "img")
    Box(modifier.clip(shape).background(t.elevated)) {
        bitmap?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) }
    }
}

/** the REPLAY wordmark, drawn as letters with the play-triangle A, the same mark as the Android app */
@Composable
fun Wordmark(height: Dp = 18.dp, lit: Color = LocalTokens.current.accent) {
    val ink = LocalTokens.current.ink
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("REPL", color = ink, fontSize = (height.value * 1.05f).sp, fontWeight = FontWeight.Light, letterSpacing = (height.value * 0.32f).sp)
        Canvas(Modifier.size(height * 0.95f)) {
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width * 0.12f, size.height * 0.08f); lineTo(size.width * 0.95f, size.height * 0.5f); lineTo(size.width * 0.12f, size.height * 0.92f); close()
            }
            drawPath(p, lit, style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.12f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        Spacer(Modifier.width(height * 0.32f))
        Text("Y", color = ink, fontSize = (height.value * 1.05f).sp, fontWeight = FontWeight.Light)
    }
}

@Composable
fun BlendMark(size: Dp) {
    Canvas(Modifier.size(size * 1.5f, size).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val r = this.size.height / 2
        drawCircle(BlendCoral, r, Offset(r, r))
        drawCircle(BlendTeal, r, Offset(this.size.width - r, r), blendMode = BlendMode.Screen)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Tip(text: String, content: @Composable () -> Unit) {
    val t = LocalTokens.current
    TooltipArea(
        tooltip = { Text(text, color = t.ink, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(t.dialog).border(1.dp, t.border, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) },
        delayMillis = 450,
    ) { content() }
}

@Composable
fun IconButtonText(glyph: String, tip: String, active: Boolean = false, size: Dp = 36.dp, onClick: () -> Unit) {
    val t = LocalTokens.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Tip(tip) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size).clip(CircleShape).background(if (hovered) t.control else Color.Transparent)
                .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick),
        ) {
            val tint = if (active) t.accent else t.ink
            val icon = ReplayIcons.forGlyph(glyph)
            if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.55f))
            else Text(glyph, color = tint, fontSize = (size.value * 0.45f).sp)
        }
    }
}

@Composable
fun Pill(text: String, primary: Boolean = true, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalTokens.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(38.dp).clip(RoundedCornerShape(50))
            .background(if (primary) t.accent.copy(alpha = if (!enabled) 0.4f else if (hovered) 0.88f else 1f) else if (hovered) t.elevated else t.control)
            .hoverable(hover).pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
    ) { Text(text, color = if (primary) t.onAccent else t.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val t = LocalTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp)) {
        Text(text, color = t.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) Text(action, color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onAction))
    }
}

@Composable
fun EmptyNote(text: String) {
    val t = LocalTokens.current
    Text(text, color = t.inkSoft, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.card).padding(18.dp))
}

/** a card for a mix, playlist or album in the desktop grids, lifting slightly under the pointer */
@Composable
fun TileCard(title: String, subtitle: String, image: String?, width: Dp = 180.dp, onClick: () -> Unit) {
    val t = LocalTokens.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val lift by animateFloatAsState(if (hovered) 1f else 0f, tween(160), label = "lift")
    Column(
        Modifier.width(width).clip(RoundedCornerShape(14.dp)).background(if (hovered) t.elevated else t.card)
            .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(10.dp)
            .graphicsLayer { translationY = -3f * lift },
    ) {
        NetImage(image, Modifier.fillMaxWidth().height(width - 20.dp), RoundedCornerShape(10.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = t.inkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** a song row with a context menu: play next, add to queue, like or unlike */
@Composable
fun SongRow(song: Song, index: Int?, playing: Boolean, liked: Boolean, onPlay: () -> Unit, menu: List<Pair<String, () -> Unit>>) {
    val t = LocalTokens.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    ContextMenuArea(items = { menu.map { (label, action) -> ContextMenuItem(label, action) } }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (hovered) t.control else Color.Transparent)
                .hoverable(hover).clickable(onClick = onPlay).padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            if (index != null) Text("${index + 1}", color = if (playing) t.accent else t.inkSoft, fontSize = 13.sp, modifier = Modifier.width(30.dp))
            NetImage(song.thumbnail, Modifier.size(42.dp), RoundedCornerShape(8.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, color = if (playing) t.accent else t.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = t.inkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (liked) Text("♥", color = t.accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
            Text(if (song.duration > 0) "%d:%02d".format(song.duration / 60, song.duration % 60) else "", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.width(44.dp))
        }
    }
}

fun timeText(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun Spaced(content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }

// Components.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** the colours REPLAY's shared parts are drawn in; each app fills it from its theme and the playing song */
data class Look(
    val accent: Color,
    val ink: Color = Color.White,
    val inkSoft: Color = Color.White.copy(alpha = 0.68f),
    val glass: Color = Color.White.copy(alpha = 0.07f),
    val edge: Color = Color.White.copy(alpha = 0.12f),
    val page: Color = Color(0xFF120D1C),
)

/** presses in slightly under the finger or pointer, springing back */
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }.clickable(source, indication = null, enabled = enabled, onClick = onClick)
}

/** frosted glass with a hairline edge that catches the accent light along its top */
fun Modifier.glass(look: Look, radius: Dp, glow: Float = 0f): Modifier = this
    .drawBehind {
        if (glow > 0f) {
            val r = radius.toPx()
            drawRoundRect(look.accent.copy(alpha = 0.22f * glow), Offset(-3.dp.toPx(), -3.dp.toPx()), size.copy(width = size.width + 6.dp.toPx(), height = size.height + 6.dp.toPx()), CornerRadius(r + 3.dp.toPx()))
        }
    }
    .clip(RoundedCornerShape(radius))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = look.glass.alpha * 1.6f), look.glass)))
    .border(
        1.dp,
        Brush.verticalGradient(listOf(lerp(look.edge, look.accent, 0.25f + 0.3f * glow), look.edge.copy(alpha = 0.04f))),
        RoundedCornerShape(radius),
    )

/** the big search field: a glass pill lit by the accent, [trailing] on its right (a filter or mic button) */
@Composable
fun GlassSearchBar(placeholder: String, look: Look, modifier: Modifier = Modifier, onClick: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().height(54.dp).glass(look, 27.dp, glow = 0.25f).pressable(onClick = onClick).padding(start = 20.dp, end = 8.dp),
    ) {
        LineIcon(Glyph.Search, look.ink, 24.dp)
        Spacer(Modifier.width(14.dp))
        Text(placeholder, color = look.inkSoft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** a round glass button holding one icon */
@Composable
fun GlassIconButton(glyph: Glyph, look: Look, size: Dp = 40.dp, tint: Color = look.ink, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size).clip(CircleShape).background(look.ink.copy(alpha = 0.1f)).pressable(onClick = onClick)) {
        LineIcon(glyph, tint, size * 0.5f)
    }
}

/** a library shortcut: icon, name and count on a glass card */
@Composable
fun ShortcutTile(glyph: Glyph, label: String, count: String, look: Look, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.height(104.dp).glass(look, 20.dp).pressable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
    ) {
        LineIcon(glyph, lerp(look.accent, Color.White, 0.25f), 28.dp)
        Spacer(Modifier.height(8.dp))
        Text(label, color = look.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(count, color = look.inkSoft, fontSize = 13.sp, maxLines = 1)
    }
}

/** a section's heading: an accent mark or icon, the name, and its action (View All, an arrow, or Play all) on the right */
@Composable
fun SectionTitle(
    text: String,
    look: Look,
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    arrowButton: Boolean = false,
    onPlay: (() -> Unit)? = null,
    playLabel: String = "Play",
    subtitle: String? = null,
    onRefresh: (() -> Unit)? = null,
) {
    // its own layer: a heading scrolls by as a moved picture, not redrawn every frame
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.graphicsLayer().fillMaxWidth().padding(horizontal = 20.dp).padding(top = 28.dp, bottom = 12.dp)) {
        if (glyph != null) {
            LineIcon(glyph, lerp(look.accent, Color.White, 0.2f), 22.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(text, color = look.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = look.inkSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onRefresh != null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp).clip(CircleShape).background(look.ink.copy(alpha = 0.08f)).pressable(onClick = onRefresh)) {
                LineIcon(Glyph.Shuffle, look.ink, 16.dp)
            }
            Spacer(Modifier.width(8.dp))
        }
        if (onPlay != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(look.ink.copy(alpha = 0.1f)).pressable(onClick = onPlay).padding(horizontal = 12.dp),
            ) {
                LineIcon(Glyph.Play, look.ink, 14.dp)
                Spacer(Modifier.width(6.dp))
                Text(playLabel, color = look.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (onAction != null) Spacer(Modifier.width(8.dp))
        }
        if (onAction != null) {
            if (arrowButton) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp).clip(CircleShape).border(1.dp, look.ink.copy(alpha = 0.35f), CircleShape).pressable(onClick = onAction)) {
                    LineIcon(Glyph.Arrow, look.ink, 20.dp)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.pressable(onClick = onAction).padding(4.dp)) {
                    Text(action ?: "See all", color = look.inkSoft, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    LineIcon(Glyph.Chevron, look.inkSoft, 14.dp)
                }
            }
        }
    }
}

/** a mood chip: its icon over its name, on a glass tile washed with the mood's colour */
@Composable
fun MoodChip(glyph: Glyph, label: String, color: Color, look: Look, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .width(92.dp).height(80.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.12f))))
            .border(1.dp, Brush.verticalGradient(listOf(color.copy(alpha = 0.7f), color.copy(alpha = 0.15f))), RoundedCornerShape(20.dp))
            .pressable(onClick = onClick)
            .padding(8.dp),
    ) {
        LineIcon(glyph, lerp(color, Color.White, 0.35f), 28.dp)
        Spacer(Modifier.height(8.dp))
        Text(label, color = look.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * An illustrated card (a mood, genre, or mix): the painting fills it, its name sits at the bottom, and a play button
 * and the small sound mark show when [onPlay] is given. [image] lets a card show real artwork over the painting.
 */
@Composable
fun ArtCard(
    art: Art,
    title: String,
    look: Look,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tint: Color? = null,
    seed: Int = art.ordinal,
    onPlay: (() -> Unit)? = null,
    titleSize: Int = 20,
    image: (@Composable BoxScope.() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .width(width).height(height)
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f))), RoundedCornerShape(22.dp))
            .pressable(onClick = onClick),
    ) {
        CategoryArt(art, Modifier.fillMaxSize(), tint, seed)
        image?.invoke(this)
        if (onPlay != null) {
            LineIcon(Glyph.Wave, Color.White.copy(alpha = 0.8f), 22.dp, Modifier.align(Alignment.TopEnd).padding(12.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp, top = 24.dp).size(46.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f)).border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape).pressable(onClick = onPlay),
            ) { LineIcon(Glyph.Play, Color.White, 20.dp, Modifier.padding(start = 2.dp)) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
            Text(title, color = Color.White, fontSize = titleSize.sp, lineHeight = (titleSize + 3).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Continue Listening: the artwork, the song, its progress, and play/pause; [artwork] is the platform's image */
@Composable
fun ContinueCard(
    title: String,
    artist: String,
    progress: () -> Float,
    playing: Boolean,
    look: Look,
    modifier: Modifier = Modifier,
    artwork: @Composable BoxScope.() -> Unit,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(92.dp).glass(look, 22.dp).pressable(onClick = onClick).padding(10.dp),
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)).background(look.ink.copy(alpha = 0.08f)), content = artwork)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = look.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = look.inkSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(look.ink.copy(alpha = 0.16f)).drawBehind {
                val p = progress().coerceIn(0f, 1f)
                drawRoundRect(Brush.horizontalGradient(listOf(lerp(look.accent, Color.White, 0.3f), look.accent)), size = size.copy(width = size.width * p), cornerRadius = CornerRadius(size.height / 2))
            })
        }
        Spacer(Modifier.width(12.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).border(1.5.dp, look.ink.copy(alpha = 0.7f), CircleShape).pressable(onClick = onToggle)) {
            LineIcon(if (playing) Glyph.Pause else Glyph.Play, look.ink, 18.dp, Modifier.padding(start = if (playing) 0.dp else 2.dp))
        }
    }
}

/** a song card for a row: square artwork, the title and a line under it */
@Composable
fun SongTile(title: String, subtitle: String, look: Look, width: Dp = 150.dp, modifier: Modifier = Modifier, current: Boolean = false, artwork: @Composable BoxScope.() -> Unit, onClick: () -> Unit) {
    Column(modifier.width(width).pressable(onClick = onClick)) {
        Box(
            Modifier.size(width).clip(RoundedCornerShape(18.dp)).background(look.ink.copy(alpha = 0.06f))
                .then(if (current) Modifier.border(2.dp, look.accent, RoundedCornerShape(18.dp)) else Modifier),
            content = artwork,
        )
        Spacer(Modifier.height(8.dp))
        Text(title, color = look.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = look.inkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** the glass mini player's frame, lit by the playing song along its edge; the platform puts its controls inside */
fun Modifier.miniPlayerGlass(look: Look): Modifier = this.glass(look, 28.dp, glow = 0.8f)

/** a wide glass panel the height of its content */
@Composable
fun GlassPanel(look: Look, modifier: Modifier = Modifier, radius: Dp = 22.dp, content: @Composable () -> Unit) {
    Box(modifier.glass(look, radius)) { content() }
}

/** a thin progress line the width of its parent, drawn without recomposing as [progress] changes */
@Composable
fun ProgressLine(progress: () -> Float, look: Look, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(look.ink.copy(alpha = 0.15f)).drawBehind {
        drawRoundRect(look.accent, size = size.copy(width = size.width * progress().coerceIn(0f, 1f)), cornerRadius = CornerRadius(size.height / 2))
    })
}

/** the fill a selected tab's pill gets */
fun selectedPill(look: Look): Brush = Brush.verticalGradient(listOf(lerp(look.accent, Color.White, 0.25f).copy(alpha = 0.55f), look.accent.copy(alpha = 0.35f)))

@Suppress("unused")
private fun Modifier.fillHeight() = fillMaxHeight()


// ---- REPLAY 2.0 Home cards (real artwork; the platform draws the image into [artwork]) ------------------------

/** three small bars rising and falling while a song plays (still when paused or when motion is off) */
@Composable
fun PlayingBars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val clock = rememberSceneClock(playing, periodMs = 1_100, fps = 24)
    androidx.compose.foundation.Canvas(modifier.size(16.dp).graphicsLayer()) {
        val t = clock.value * 2f * Math.PI.toFloat()
        val bw = size.width / 5f
        for (i in 0..2) {
            val f = if (playing) 0.35f + 0.65f * ((kotlin.math.sin(t + i * 2.1f) + 1f) / 2f) else 0.4f
            val bh = size.height * f
            drawRoundRect(color, Offset(bw * (i * 2), size.height - bh), androidx.compose.ui.geometry.Size(bw, bh), CornerRadius(bw / 2))
        }
    }
}

/** one song: square artwork, its title and artist; the playing song shows moving bars; [onClick] plays it */
@Composable
fun SongCard(
    title: String, artist: String, look: Look, modifier: Modifier = Modifier, width: Dp = 148.dp,
    current: Boolean = false, playing: Boolean = false, artwork: @Composable BoxScope.() -> Unit, onClick: () -> Unit,
) {
    Column(modifier.width(width).pressable(onClick = onClick)) {
        Box(Modifier.size(width).clip(RoundedCornerShape(14.dp)).background(look.ink.copy(alpha = 0.06f))) {
            artwork()
            if (current) {
                Box(Modifier.matchParentSizeCompat().background(Color.Black.copy(alpha = 0.35f)))
                PlayingBars(playing, Color.White, Modifier.align(Alignment.Center).size(26.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = if (current) look.accent else look.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(artist, color = look.inkSoft, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** a compact song row for two-row grids: small artwork, title and artist */
@Composable
fun SongRowCard(
    title: String, artist: String, look: Look, modifier: Modifier = Modifier, width: Dp = 280.dp,
    current: Boolean = false, playing: Boolean = false, artwork: @Composable BoxScope.() -> Unit, onClick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.width(width).height(60.dp).clip(RoundedCornerShape(12.dp)).pressable(onClick = onClick)) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(look.ink.copy(alpha = 0.06f))) {
            artwork()
            if (current) {
                Box(Modifier.matchParentSizeCompat().background(Color.Black.copy(alpha = 0.4f)))
                PlayingBars(playing, Color.White, Modifier.align(Alignment.Center))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (current) look.accent else look.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = look.inkSoft, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** an album, release or playlist: its cover, name and a line (a release date, a count) */
@Composable
fun CoverCard(title: String, line: String, look: Look, modifier: Modifier = Modifier, width: Dp = 148.dp, badge: String? = null, artwork: @Composable BoxScope.() -> Unit, onClick: () -> Unit) {
    Column(modifier.width(width).pressable(onClick = onClick)) {
        Box(Modifier.size(width).clip(RoundedCornerShape(14.dp)).background(look.ink.copy(alpha = 0.06f))) {
            artwork()
            if (badge != null) Text(
                badge, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = look.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(line, color = look.inkSoft, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** a mix: four of its songs' covers in a square, its name over a shade of the accent, and its play button */
@Composable
fun MixCover(
    title: String, line: String, look: Look, covers: List<@Composable BoxScope.() -> Unit>, modifier: Modifier = Modifier, width: Dp = 168.dp,
    onPlay: (() -> Unit)? = null, onClick: () -> Unit,
) {
    Column(modifier.width(width).pressable(onClick = onClick)) {
        Box(Modifier.size(width).clip(RoundedCornerShape(16.dp)).background(look.ink.copy(alpha = 0.06f))) {
            Column(Modifier.matchParentSizeCompat()) {
                for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) Box(Modifier.weight(1f).fillMaxHeight()) { covers.getOrNull(r * 2 + c)?.invoke(this) } }
            }
            Box(Modifier.matchParentSizeCompat().background(Brush.verticalGradient(listOf(Color.Transparent, look.page.copy(alpha = 0.15f), look.accent.copy(alpha = 0.55f).compositeOverBlack()))))
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp, end = 52.dp))
            if (onPlay != null) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).size(38.dp).clip(CircleShape).background(Color.White).pressable(onClick = onPlay),
            ) { LineIcon(Glyph.Play, Color.Black, 16.dp, Modifier.padding(start = 2.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        Text(line, color = look.inkSoft, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** an artist: their picture in a circle and their name */
@Composable
fun ArtistCircle(name: String, look: Look, modifier: Modifier = Modifier, size: Dp = 112.dp, artwork: @Composable BoxScope.() -> Unit, onClick: () -> Unit) {
    Column(modifier.width(size).pressable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(SongColours.tone(look.accent, minLight = 0.3f, maxLight = 0.4f, satScale = 0.6f), SongColours.tone(look.accent, minLight = 0.14f, maxLight = 0.2f, satScale = 0.6f))))) {
            // the initials under the picture: what shows while it loads, or for good when there's none
            Text(name.split(' ', '-').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }, color = Color.White.copy(alpha = 0.9f),
                fontSize = (size.value * 0.3f).sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
            artwork()
        }
        Spacer(Modifier.height(8.dp))
        Text(name, color = look.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** a category (a mood, genre or language): real artwork under a wash of its colour, its name bold at the bottom */
@Composable
fun CategoryCover(title: String, color: Color, modifier: Modifier = Modifier, width: Dp = 150.dp, height: Dp = 96.dp, artwork: (@Composable BoxScope.() -> Unit)? = null, onClick: () -> Unit) {
    // deep, muted colour (never neon), the artwork showing through toward the right
    Box(modifier.width(width).height(height).clip(RoundedCornerShape(16.dp)).background(SongColours.tone(color, minLight = 0.16f, maxLight = 0.26f, satScale = 0.6f)).pressable(onClick = onClick)) {
        artwork?.invoke(this)
        Box(Modifier.matchParentSizeCompat().background(Brush.linearGradient(listOf(SongColours.tone(color, minLight = 0.2f, maxLight = 0.3f, satScale = 0.6f).copy(alpha = 0.94f), SongColours.tone(color, minLight = 0.08f, maxLight = 0.16f, satScale = 0.6f).copy(alpha = 0.3f)))))
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxSize()

private fun Color.compositeOverBlack(): Color = Color(red * alpha, green * alpha, blue * alpha, 1f).copy(alpha = 0.85f)

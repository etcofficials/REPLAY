// LineIcons.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** REPLAY's line icons: one stroke weight, round ends, drawn the same on Android and Windows */
enum class Glyph {
    Heart, HeartFilled, Playlist, Disc, Person, Search, Sliders, Bell, Play, Pause, Next, Previous, Mic, Leaf, Bolt, Moon,
    Sun, Rain, Infinity, Chevron, Arrow, Blossom, Torii, Home, Library, Wave, Plus, Shuffle, Clock, Sparkle, Train, Book,
}

@Composable
fun LineIcon(icon: Glyph, tint: Color, size: Dp = 24.dp, modifier: Modifier = Modifier, weight: Float = 1.8f) {
    // drawn once into the layer's display list (the shapes are built again only when the icon, colour or size changes),
    // so scrolling past a row of icons doesn't rebuild every path on every frame
    androidx.compose.foundation.layout.Spacer(modifier.size(size).graphicsLayer().drawWithCache { onDrawBehind { drawLineIcon(icon, tint, weight) } })
}

/** draws [icon] in a 24-unit box scaled to this scope */
fun DrawScope.drawLineIcon(icon: Glyph, tint: Color, weight: Float = 1.8f) {
    val u = size.minDimension / 24f
    fun o(x: Float, y: Float) = Offset(x * u, y * u)
    val stroke = Stroke(width = weight * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, o(x1, y1), o(x2, y2), strokeWidth = weight * u, cap = StrokeCap.Round)
    fun path(fill: Boolean = false, build: Path.() -> Unit) {
        val p = Path().apply(build)
        if (fill) drawPath(p, tint) else drawPath(p, tint, style = stroke)
    }
    fun Path.m(x: Float, y: Float) = moveTo(x * u, y * u)
    fun Path.l(x: Float, y: Float) = lineTo(x * u, y * u)
    fun Path.c(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = cubicTo(x1 * u, y1 * u, x2 * u, y2 * u, x * u, y * u)
    when (icon) {
        Glyph.Heart, Glyph.HeartFilled -> path(icon == Glyph.HeartFilled) {
            m(12f, 20f); c(5f, 15.5f, 2.5f, 12f, 2.5f, 8.5f); c(2.5f, 5.6f, 4.8f, 3.5f, 7.5f, 3.5f); c(9.4f, 3.5f, 11f, 4.6f, 12f, 6.2f)
            c(13f, 4.6f, 14.6f, 3.5f, 16.5f, 3.5f); c(19.2f, 3.5f, 21.5f, 5.6f, 21.5f, 8.5f); c(21.5f, 12f, 19f, 15.5f, 12f, 20f); close()
        }
        Glyph.Playlist -> {
            line(3f, 6f, 15f, 6f); line(3f, 11f, 15f, 11f); line(3f, 16f, 10f, 16f)
            drawCircle(tint, 2.2f * u, o(16.5f, 17.5f), style = stroke); line(18.7f, 17.5f, 18.7f, 8f); line(18.7f, 8f, 21.5f, 9f)
        }
        Glyph.Disc -> { drawCircle(tint, 9f * u, o(12f, 12f), style = stroke); drawCircle(tint, 2.6f * u, o(12f, 12f), style = stroke) }
        Glyph.Person -> {
            drawCircle(tint, 4f * u, o(12f, 8f), style = stroke)
            path { m(4f, 20.5f); c(4.6f, 16.5f, 7.9f, 14f, 12f, 14f); c(16.1f, 14f, 19.4f, 16.5f, 20f, 20.5f) }
        }
        Glyph.Search -> { drawCircle(tint, 7f * u, o(10.5f, 10.5f), style = stroke); line(15.6f, 15.6f, 21f, 21f) }
        Glyph.Sliders -> {
            line(3f, 7f, 21f, 7f); line(3f, 17f, 21f, 17f)
            drawCircle(tint, 2.4f * u, o(15f, 7f)); drawCircle(tint, 2.4f * u, o(9f, 17f))
        }
        Glyph.Bell -> {
            path { m(6f, 16.5f); l(6f, 10.5f); c(6f, 7f, 8.7f, 4.5f, 12f, 4.5f); c(15.3f, 4.5f, 18f, 7f, 18f, 10.5f); l(18f, 16.5f); l(19.5f, 18f); l(4.5f, 18f); close() }
            path { m(10f, 20.5f); c(10.5f, 21.4f, 13.5f, 21.4f, 14f, 20.5f) }
        }
        Glyph.Play -> path(fill = true) { m(7f, 4.5f); l(19.5f, 12f); l(7f, 19.5f); close() }
        Glyph.Pause -> { drawRoundRect(tint, o(6f, 4.5f), Size(4f * u, 15f * u), CornerRadius(1.2f * u)); drawRoundRect(tint, o(14f, 4.5f), Size(4f * u, 15f * u), CornerRadius(1.2f * u)) }
        Glyph.Next -> { path(fill = true) { m(3f, 5f); l(12f, 12f); l(3f, 19f); close() }; path(fill = true) { m(11.5f, 5f); l(20.5f, 12f); l(11.5f, 19f); close() } }
        Glyph.Previous -> { path(fill = true) { m(21f, 5f); l(12f, 12f); l(21f, 19f); close() }; path(fill = true) { m(12.5f, 5f); l(3.5f, 12f); l(12.5f, 19f); close() } }
        Glyph.Mic -> {
            drawRoundRect(tint, o(9f, 3f), Size(6f * u, 11f * u), CornerRadius(3f * u), style = stroke)
            path { m(5.5f, 11f); c(5.5f, 15f, 8.5f, 17.5f, 12f, 17.5f); c(15.5f, 17.5f, 18.5f, 15f, 18.5f, 11f) }
            line(12f, 17.5f, 12f, 21f)
        }
        Glyph.Leaf -> {
            path { m(4f, 20f); c(4f, 10f, 10f, 4f, 20.5f, 3.5f); c(20f, 14f, 14f, 20f, 4f, 20f); close() }
            line(4f, 20f, 13f, 11f)
        }
        Glyph.Bolt -> path { m(13.5f, 2.5f); l(5f, 13.5f); l(11.5f, 13.5f); l(10.5f, 21.5f); l(19f, 10.5f); l(12.5f, 10.5f); close() }
        Glyph.Moon -> path { m(20f, 14.5f); c(18.8f, 15f, 17.5f, 15.3f, 16f, 15.3f); c(11.3f, 15.3f, 7.5f, 11.5f, 7.5f, 6.8f); c(7.5f, 5.5f, 7.8f, 4.3f, 8.3f, 3.2f); c(4.7f, 4.5f, 2.5f, 8f, 2.5f, 11.8f); c(2.5f, 17f, 6.8f, 21.3f, 12f, 21.3f); c(15.7f, 21.3f, 18.8f, 18.8f, 20f, 14.5f); close() }
        Glyph.Sun -> {
            drawCircle(tint, 4.2f * u, o(12f, 12f), style = stroke)
            for (i in 0 until 8) { val a = i * PI / 4; line(12f + 7f * cos(a).toFloat(), 12f + 7f * sin(a).toFloat(), 12f + 9.5f * cos(a).toFloat(), 12f + 9.5f * sin(a).toFloat()) }
        }
        Glyph.Rain -> {
            path { m(7f, 15f); c(4.5f, 15f, 3f, 13.3f, 3f, 11.3f); c(3f, 9.2f, 4.7f, 7.6f, 6.8f, 7.6f); c(7.6f, 5f, 9.7f, 3.5f, 12.2f, 3.5f); c(15.3f, 3.5f, 17.6f, 5.8f, 17.8f, 8.6f); c(19.7f, 8.8f, 21f, 10.3f, 21f, 12f); c(21f, 13.7f, 19.6f, 15f, 17.8f, 15f); close() }
            line(8f, 18f, 7f, 21f); line(12f, 18f, 11f, 21f); line(16f, 18f, 15f, 21f)
        }
        Glyph.Infinity -> path { m(12f, 12f); c(9.5f, 8f, 3.5f, 8f, 3.5f, 12f); c(3.5f, 16f, 9.5f, 16f, 12f, 12f); c(14.5f, 8f, 20.5f, 8f, 20.5f, 12f); c(20.5f, 16f, 14.5f, 16f, 12f, 12f); close() }
        Glyph.Chevron -> path { m(9f, 5.5f); l(15.5f, 12f); l(9f, 18.5f) }
        Glyph.Arrow -> { line(4.5f, 12f, 19f, 12f); path { m(13f, 6f); l(19f, 12f); l(13f, 18f) } }
        Glyph.Blossom -> {
            for (i in 0 until 5) rotate(i * 72f, o(12f, 12f)) { drawOval(tint, o(9.6f, 2.8f), Size(4.8f * u, 8.4f * u)) }
            drawCircle(Color.White.copy(alpha = 0.85f), 1.8f * u, o(12f, 12f))
        }
        Glyph.Torii -> {
            path { m(2.5f, 5f); c(8f, 6.5f, 16f, 6.5f, 21.5f, 5f) }
            line(4.5f, 9.5f, 19.5f, 9.5f); line(7f, 6.2f, 7f, 21f); line(17f, 6.2f, 17f, 21f); line(12f, 6.5f, 12f, 9.5f)
        }
        Glyph.Home -> {
            path { m(3.5f, 11f); l(12f, 3.8f); l(20.5f, 11f) }
            path { m(5.5f, 9.5f); l(5.5f, 20f); l(18.5f, 20f); l(18.5f, 9.5f) }
            drawRoundRect(tint, o(10f, 14f), Size(4f * u, 6f * u), CornerRadius(1f * u), style = stroke)
        }
        Glyph.Library -> {
            drawRoundRect(tint, o(6.5f, 3.5f), Size(14f * u, 14f * u), CornerRadius(3f * u), style = stroke)
            path { m(3.5f, 7f); l(3.5f, 17.5f); c(3.5f, 19.2f, 4.8f, 20.5f, 6.5f, 20.5f); l(17f, 20.5f) }
            drawCircle(tint, 1.8f * u, o(12.5f, 13f), style = stroke); line(14.3f, 13f, 14.3f, 7f); line(14.3f, 7f, 16.5f, 7.8f)
        }
        Glyph.Wave -> { val hs = floatArrayOf(4f, 9f, 14f, 7f, 11f, 5f, 8f); hs.forEachIndexed { i, hh -> line(3f + i * 3f, 12f - hh / 2, 3f + i * 3f, 12f + hh / 2) } }
        Glyph.Plus -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Glyph.Shuffle -> {
            path { m(3f, 7f); l(7f, 7f); c(12f, 7f, 12f, 17f, 17f, 17f); l(20.5f, 17f) }
            path { m(3f, 17f); l(7f, 17f); c(9f, 17f, 10f, 15.5f, 11f, 14f) }
            path { m(13f, 10f); c(14f, 8.5f, 15f, 7f, 17f, 7f); l(20.5f, 7f) }
            path { m(18f, 4.5f); l(20.5f, 7f); l(18f, 9.5f) }; path { m(18f, 14.5f); l(20.5f, 17f); l(18f, 19.5f) }
        }
        Glyph.Clock -> { drawCircle(tint, 9f * u, o(12f, 12f), style = stroke); line(12f, 7f, 12f, 12f); line(12f, 12f, 15.5f, 14f) }
        Glyph.Sparkle -> path { m(12f, 3f); c(12.6f, 8.4f, 15.6f, 11.4f, 21f, 12f); c(15.6f, 12.6f, 12.6f, 15.6f, 12f, 21f); c(11.4f, 15.6f, 8.4f, 12.6f, 3f, 12f); c(8.4f, 11.4f, 11.4f, 8.4f, 12f, 3f); close() }
        Glyph.Train -> {
            drawRoundRect(tint, o(5f, 3f), Size(14f * u, 14f * u), CornerRadius(3.5f * u), style = stroke)
            line(5f, 10f, 19f, 10f); drawCircle(tint, 1.1f * u, o(9f, 13.5f)); drawCircle(tint, 1.1f * u, o(15f, 13.5f))
            line(8f, 17f, 6f, 21f); line(16f, 17f, 18f, 21f)
        }
        Glyph.Book -> {
            path { m(12f, 6f); c(9.5f, 4.5f, 6f, 4.3f, 3f, 5f); l(3f, 19f); c(6f, 18.3f, 9.5f, 18.5f, 12f, 20f); c(14.5f, 18.5f, 18f, 18.3f, 21f, 19f); l(21f, 5f); c(18f, 4.3f, 14.5f, 4.5f, 12f, 6f); close() }
            line(12f, 6f, 12f, 20f)
        }
    }
}

// Botanical.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.art

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel
import kotlin.math.PI
import kotlin.math.sin

/**
 * REPLAY's botanical art (ETC Labs): leaves drawn as vectors, no bitmaps, so they're sharp at any density and cost
 * almost nothing to keep. Three kinds: the ginkgo fan (Search), a broad houseplant leaf (Settings) and a maple leaf
 * (Profile). A cluster sways slowly from each leaf's stem, every leaf on its own phase so they never move in step.
 * The sway runs only while the page is in front (paused when it's covered or the app is in the background), is halved
 * on Battery Saver or a warm phone, and stops altogether under minimal motion (hot, or Android's animations off).
 * It never takes touches: it only draws.
 */
enum class LeafKind { Ginkgo, Broad, Maple }

/** one leaf: where its stem sits (fractions of the cluster's box), its size, resting angle, kind, colours and phase */
@Immutable
data class Leaf(
    val x: Float,
    val y: Float,
    val size: Dp,
    val angle: Float,
    val kind: LeafKind,
    val light: Color,
    val dark: Color,
    val phase: Float = 0f,
    /** how far it sways either way, in degrees */
    val sway: Float = 4f,
)

/**
 * 0..1 over a slow cycle while the page is resumed and motion allows; null when things should stay still.
 *
 * It ticks [fps] times a second, not on every display frame. A slow sway or drift looks the same at 8-24 steps a
 * second, and an endless animation at display rate kept the whole page redrawing about 60 times a second even with
 * nothing happening (measured on an OPPO CPH2179: one core near 100% on an idle Home). Reduced motion halves both the
 * speed and the tick rate.
 */
@Composable
fun rememberSwayClock(periodMs: Int = 7_000, fps: Int = 20): State<Float>? {
    val motion = rememberMotionLevel()
    var resumed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val clock = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val running = motion != MotionLevel.Minimal && resumed
    val period = (if (motion == MotionLevel.Reduced) periodMs * 2 else periodMs).coerceAtLeast(1)
    val rate = (if (motion == MotionLevel.Reduced) fps / 2 else fps).coerceIn(1, 60)
    androidx.compose.runtime.LaunchedEffect(running, period, rate) {
        if (!running) return@LaunchedEffect
        val start = android.os.SystemClock.uptimeMillis() - (clock.floatValue * period).toLong()
        while (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive != false) {
            clock.floatValue = ((android.os.SystemClock.uptimeMillis() - start) % period) / period.toFloat()
            kotlinx.coroutines.delay(1_000L / rate)
        }
    }
    return if (running) clock else null
}

/**
 * A cluster of [leaves] filling its box. [alpha] lets a page fade the leaves as it scrolls. Drawing happens in its own
 * layer, so the per-frame sway redraws only this canvas, never the page around it.
 */
@Composable
fun LeafCluster(leaves: List<Leaf>, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }) {
    val clock = rememberSwayClock()
    Canvas(modifier.graphicsLayer { this.alpha = alpha() }) {
        val t = clock?.value ?: 0f
        leaves.forEach { leaf ->
            val wave = sin((t + leaf.phase) * 2 * PI).toFloat()
            val px = leaf.size.toPx()
            val base = Offset(size.width * leaf.x, size.height * leaf.y)
            // a small float along with the turn, so the leaf seems to hang in moving air rather than rotate on a pin
            translate(base.x, base.y + wave * px * 0.015f) {
                rotate(leaf.angle + wave * leaf.sway, pivot = Offset.Zero) {
                    when (leaf.kind) {
                        LeafKind.Ginkgo -> ginkgo(px, leaf.light, leaf.dark)
                        LeafKind.Broad -> broad(px, leaf.light, leaf.dark)
                        LeafKind.Maple -> maple(px, leaf.light, leaf.dark)
                    }
                }
            }
        }
    }
}

// the leaf shapes are drawn from the stem at (0,0), growing up (negative y), [s] tall

private fun DrawScope.ginkgo(s: Float, light: Color, dark: Color) {
    val stem = s * 0.42f
    drawLine(dark, Offset.Zero, Offset(0f, -stem), strokeWidth = s * 0.025f, cap = StrokeCap.Round)
    val fan = Path().apply {
        moveTo(0f, -stem)
        cubicTo(-s * 0.18f, -stem - s * 0.10f, -s * 0.48f, -stem - s * 0.30f, -s * 0.44f, -stem - s * 0.52f)
        // the scalloped outer edge, with the ginkgo's notch in the middle
        quadraticTo(-s * 0.24f, -stem - s * 0.62f, -s * 0.05f, -stem - s * 0.54f)
        lineTo(0f, -stem - s * 0.42f)
        lineTo(s * 0.05f, -stem - s * 0.54f)
        quadraticTo(s * 0.24f, -stem - s * 0.62f, s * 0.44f, -stem - s * 0.52f)
        cubicTo(s * 0.48f, -stem - s * 0.30f, s * 0.18f, -stem - s * 0.10f, 0f, -stem)
        close()
    }
    drawPath(fan, Brush.linearGradient(listOf(light, dark), start = Offset(0f, -stem - s * 0.6f), end = Offset(0f, -stem)))
    // fine veins fanning out
    for (i in -3..3) {
        val a = i * 0.12f
        drawLine(dark.copy(alpha = 0.35f), Offset(0f, -stem), Offset(s * 0.42f * sin(a), -stem - s * 0.5f * kotlin.math.cos(a)), strokeWidth = s * 0.006f)
    }
}

private fun DrawScope.broad(s: Float, light: Color, dark: Color) {
    val stem = s * 0.12f
    drawLine(dark, Offset.Zero, Offset(0f, -stem), strokeWidth = s * 0.03f, cap = StrokeCap.Round)
    val blade = Path().apply {
        moveTo(0f, -stem)
        cubicTo(-s * 0.42f, -stem - s * 0.12f, -s * 0.40f, -stem - s * 0.66f, 0f, -s)
        cubicTo(s * 0.40f, -stem - s * 0.66f, s * 0.42f, -stem - s * 0.12f, 0f, -stem)
        close()
    }
    drawPath(blade, Brush.linearGradient(listOf(light, dark), start = Offset(-s * 0.3f, -s), end = Offset(s * 0.3f, -stem)))
    drawLine(dark.copy(alpha = 0.55f), Offset(0f, -stem), Offset(0f, -s * 0.94f), strokeWidth = s * 0.014f, cap = StrokeCap.Round)
    for (i in 1..4) {
        val y = -stem - s * 0.17f * i
        drawLine(dark.copy(alpha = 0.3f), Offset(0f, y), Offset(-s * 0.22f, y - s * 0.12f), strokeWidth = s * 0.008f)
        drawLine(dark.copy(alpha = 0.3f), Offset(0f, y), Offset(s * 0.22f, y - s * 0.12f), strokeWidth = s * 0.008f)
    }
}

private fun DrawScope.maple(s: Float, light: Color, dark: Color) {
    val stem = s * 0.22f
    drawLine(dark, Offset.Zero, Offset(0f, -stem), strokeWidth = s * 0.022f, cap = StrokeCap.Round)
    val c = Offset(0f, -stem - s * 0.30f)
    // five pointed lobes around the centre, the top one longest
    val lobes = listOf(-90f to 0.52f, -30f to 0.44f, -150f to 0.44f, 25f to 0.30f, 155f to 0.30f)
    val leaf = Path().apply {
        moveTo(0f, -stem)
        val sorted = lobes.sortedBy { ((it.first + 360f + 90f) % 360f) }
        var first = true
        sorted.forEach { (deg, len) ->
            val r = deg * PI.toFloat() / 180f
            val tip = Offset(c.x + kotlin.math.cos(r) * s * len, c.y + sin(r) * s * len)
            val l = (deg - 22f) * PI.toFloat() / 180f
            val rr = (deg + 22f) * PI.toFloat() / 180f
            val inL = Offset(c.x + kotlin.math.cos(l) * s * len * 0.42f, c.y + sin(l) * s * len * 0.42f)
            val inR = Offset(c.x + kotlin.math.cos(rr) * s * len * 0.42f, c.y + sin(rr) * s * len * 0.42f)
            if (first) { lineTo(inL.x, inL.y); first = false } else lineTo(inL.x, inL.y)
            lineTo(tip.x, tip.y)
            lineTo(inR.x, inR.y)
        }
        close()
    }
    drawPath(leaf, Brush.radialGradient(listOf(light, dark), center = c, radius = s * 0.55f))
    lobes.forEach { (deg, len) ->
        val r = deg * PI.toFloat() / 180f
        drawLine(dark.copy(alpha = 0.45f), c, Offset(c.x + kotlin.math.cos(r) * s * len * 0.85f, c.y + sin(r) * s * len * 0.85f), strokeWidth = s * 0.008f)
    }
}

/**
 * The organic shapes behind a botanical page: two or three soft curved bands of colour and a pool of light, drawn once
 * per size and never animated, so scrolling over them costs nothing.
 */
@Composable
fun OrganicBackdrop(
    base: Color,
    bands: List<Color>,
    light: Color,
    lightAt: Offset = Offset(0.85f, 0.05f),
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val paths = bands.mapIndexed { i, _ ->
                    val top = h * (0.12f + 0.20f * i)
                    Path().apply {
                        moveTo(0f, top + h * 0.08f)
                        cubicTo(w * 0.30f, top - h * 0.06f, w * 0.62f, top + h * 0.16f, w, top)
                        lineTo(w, top + h * 0.06f)
                        cubicTo(w * 0.62f, top + h * 0.22f, w * 0.30f, top + h * 0.02f, 0f, top + h * 0.15f)
                        close()
                    }
                }
                val glow = Brush.radialGradient(listOf(light, Color.Transparent), center = Offset(w * lightAt.x, h * lightAt.y), radius = w * 0.9f)
                onDrawBehind {
                    drawRect(base)
                    paths.forEachIndexed { i, p -> drawPath(p, Brush.horizontalGradient(listOf(Color.Transparent, bands[i], Color.Transparent))) }
                    drawRect(glow)
                }
            },
    )
}

/** a thin curved line of light along an edge, the kind the references use to frame a hero */
fun DrawScope.edgeSweep(color: Color, fromY: Float, toY: Float, width: Dp = 1.dp) {
    val p = Path().apply {
        moveTo(0f, size.height * fromY)
        cubicTo(size.width * 0.35f, size.height * (fromY - 0.08f), size.width * 0.7f, size.height * (toY + 0.05f), size.width, size.height * toY)
    }
    drawPath(p, Brush.horizontalGradient(listOf(Color.Transparent, color, Color.Transparent)), style = Stroke(width.toPx()))
}

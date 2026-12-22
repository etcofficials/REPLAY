// Scenes.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** REPLAY's blossom palette, warmed or cooled toward the playing song's colour by [tint] (a third of the way) */
class ScenePalette(private val tint: Color?) {
    private fun t(c: Color, amount: Float = 0.28f) = if (tint == null || tint.alpha == 0f) c else lerp(c, tint, amount)
    val skyTop = t(Color(0xFF2B1F4D))
    val skyHigh = t(Color(0xFF5B3F86))
    val skyMid = t(Color(0xFFB0679F), 0.22f)
    val skyLow = t(Color(0xFFF19A9C), 0.15f)
    val horizon = t(Color(0xFFFFC59A), 0.1f)
    val cloudTop = t(Color(0xFF6A4C8C).copy(alpha = 0.85f))
    val cloudLit = t(Color(0xFFF6A7B9), 0.15f)
    val far = t(Color(0xFF7D63A6))
    val mid = t(Color(0xFF4E3B74))
    val near = t(Color(0xFF2A1E3F))
    val ink = t(Color(0xFF160F22), 0.1f)
    val petals = listOf(Color(0xFFFFC7DA), Color(0xFFF7A8C8), Color(0xFFFFD9E6), Color(0xFFEE8FB8)).map { t(it, 0.12f) }
    val heart = Color(0xFFC2416F)
    val wood = Color(0xFF3B2433)
    val lamp = Color(0xFFFFC27A)
    val sun = Color(0xFFFFE6C2)
    val halo = t(Color(0xFFFF9E8A), 0.1f)
}

enum class SceneKind { Home, Search }

/**
 * The scene behind the top of Home or Search: a dusk sky in REPLAY's blossom colours, tinted by the playing song,
 * fading into [fadeTo] at the bottom so the page carries on from it. Painted once and cached; only the falling petals
 * move (and only while [animate] is on: the platform turns it off for reduced motion, in the background, or when the
 * scene is scrolled away).
 */
@Composable
fun BlossomSky(kind: SceneKind, tint: Color?, fadeTo: Color, animate: Boolean, modifier: Modifier = Modifier, petalFps: Int = 30) {
    val palette = remember(tint) { ScenePalette(tint) }
    Box(modifier) {
        Box(
            Modifier.fillMaxSize()
                // painted once into a picture: the falling petals and scrolling never repaint the scene underneath
                .paintedOnce {
                    when (kind) {
                        SceneKind.Home -> drawDusk(this, palette)
                        SceneKind.Search -> drawMountain(this, palette)
                    }
                    // a soft shade where the greeting or heading sits, so white words stay readable on the light sky
                    val shadeAt = if (kind == SceneKind.Home) Offset(size.width * 0.25f, size.height * 0.3f) else Offset(size.width * 0.25f, size.height * 0.62f)
                    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.26f), Color.Transparent), shadeAt, size.width * 0.62f), size.width * 0.62f, shadeAt)
                    // the scene settles into the page below it, and stays readable under the status bar
                    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), 0f, size.height * 0.16f))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, fadeTo.copy(alpha = 0.75f), fadeTo), size.height * 0.62f, size.height))
                },
        )
        Petals(palette.petals, animate, Modifier.fillMaxSize(), count = 9, fps = petalFps)
    }
}

/** a slow clock from 0 to 1 over [periodMs], updated at most [fps] times a second while [running] */
@Composable
fun rememberSceneClock(running: Boolean, periodMs: Int = 16_000, fps: Int = 30): State<Float> {
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running, periodMs, fps) {
        if (!running) return@LaunchedEffect
        // sleeps between steps: a loop waiting on every frame kept a 120 Hz phone waking 120 times a second. Each step is
        // written inside the frame it asks for, so it's drawn in that same frame (it used to be written after the frame,
        // which asked for a second one: two frames per step). Waiting for a frame also stops the clock while the app or
        // window is hidden, so nothing wakes in the background
        val step = 1_000L / fps.coerceIn(1, 60)
        val start = System.nanoTime() / 1_000_000L - (clock.floatValue * periodMs).toLong()
        while (true) {
            withFrameNanos { clock.floatValue = ((System.nanoTime() / 1_000_000L - start) % periodMs) / periodMs.toFloat() }
            // wakes on the shared step boundary, so every scene clock (and Android's edge light) changes in the same frame
            // instead of each asking for frames of its own
            kotlinx.coroutines.delay(SceneTick.untilNext(step))
        }
    }
    return clock
}

/** petals drifting down and across, each on its own path; a handful only, drawn in their own small layer */
@Composable
fun Petals(colors: List<Color>, animate: Boolean, modifier: Modifier, count: Int = 8, fps: Int = 30) {
    val clock = rememberSceneClock(animate, periodMs = 14_000, fps = fps)
    val seeds = remember(count) { List(count) { Random(it * 977 + 13).let { r -> floatArrayOf(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 0.8f, r.nextFloat(), r.nextFloat() * 360f) } } }
    // in a layer of its own, so each petal frame redraws only the petals, nothing around them
    Canvas(modifier.graphicsLayer()) {
        val t = clock.value
        seeds.forEachIndexed { i, s ->
            val p = (t * s[2] + s[0]) % 1f
            val x = size.width * ((s[1] + p * 0.35f + 0.04f * sin((p * 6 + s[3] * 6) * PI).toFloat()) % 1.05f)
            val y = size.height * (p * 0.9f)
            val r = (5f + s[3] * 4f) * density / 2f * 1.6f
            val alpha = (if (p < 0.1f) p / 0.1f else if (p > 0.85f) (1 - p) / 0.15f else 1f) * 0.85f
            rotate(s[4] + p * 540f, Offset(x, y)) {
                drawOval(colors[i % colors.size].copy(alpha = alpha), Offset(x - r, y - r * 0.6f), Size(r * 2, r * 1.2f))
            }
        }
    }
}

// ---- Home: dusk over the sea, from a window with blossoms --------------------------------------------------

private fun drawDusk(d: DrawScope, p: ScenePalette) {
    val w = d.size.width
    val h = d.size.height
    val horizon = h * 0.60f
    Paint.sky(d, listOf(0f to p.skyTop, 0.28f to p.skyHigh, 0.52f to p.skyMid, 0.78f to p.skyLow, 1f to p.horizon), 0f, horizon)
    Paint.sun(d, Offset(w * 0.64f, horizon - h * 0.035f), w * 0.045f, p.sun, p.halo)
    Paint.streaks(d, horizon - h * 0.12f, p.cloudLit.copy(alpha = 0.55f), 3, 6)
    Paint.cloud(d, Offset(w * 0.30f, h * 0.20f), w * 0.70f, h * 0.10f, p.cloudTop, p.cloudLit, 11)
    Paint.cloud(d, Offset(w * 0.86f, h * 0.30f), w * 0.55f, h * 0.08f, p.cloudTop, p.cloudLit, 12)
    Paint.cloud(d, Offset(w * 0.20f, h * 0.43f), w * 0.60f, h * 0.06f, p.cloudTop.copy(alpha = 0.7f), p.cloudLit, 13)
    Paint.cloud(d, Offset(w * 0.78f, h * 0.49f), w * 0.48f, h * 0.05f, p.cloudTop.copy(alpha = 0.6f), p.horizon.copy(alpha = 0.9f), 14)
    // far hills and the sea catching the sun
    Paint.hills(d, horizon + h * 0.004f, h * 0.035f, p.far, 21, waves = 2, bottom = horizon + h * 0.01f)
    Paint.hills(d, horizon + h * 0.006f, h * 0.02f, lerp(p.far, p.mid, 0.4f), 23, waves = 4, bottom = horizon + h * 0.012f)
    Paint.water(d, horizon, h * 0.80f, p.near, lerp(p.skyMid, p.far, 0.5f), p.sun, w * 0.64f, 5)
    Paint.hills(d, h * 0.70f, h * 0.025f, p.mid, 22, waves = 2)
    Paint.city(d, h * 0.705f, h * 0.035f, p.mid, p.lamp, 31, from = w * 0.05f, to = w * 0.5f)
    // the window: its frame on the right, the sill along the bottom, warm light from the room
    // a thin window post on the right, warm light from the room catching it
    d.drawRect(Brush.horizontalGradient(listOf(p.ink.copy(alpha = 0f), p.ink.copy(alpha = 0.85f), p.ink), w * 0.93f, w * 0.97f), Offset(w * 0.93f, 0f), Size(w * 0.07f, h))
    Paint.glow(d, Offset(w * 0.98f, h * 0.66f), w * 0.2f, p.lamp, 0.55f)
    d.drawRect(Brush.verticalGradient(listOf(lerp(p.near, p.lamp, 0.25f), p.ink), h * 0.76f, h * 0.84f), Offset(0f, h * 0.76f), Size(w, h * 0.24f))
    d.drawRect(p.lamp.copy(alpha = 0.35f), Offset(0f, h * 0.76f), Size(w, h * 0.004f))
    Paint.headphones(d, Offset(w * 0.72f, h * 0.745f), minOf(w * 0.22f, h * 0.2f), Color(0xFF1C1424), lerp(p.cloudLit, Color.White, 0.3f), Color(0xFFFF7FC8))
    // blossoms over the top of the window and in the lower corner
    Paint.branch(d, Offset(-w * 0.06f, h * 0.06f), Offset(w * 0.42f, h * 0.02f), 0.10f, w * 0.026f, p.wood, p.petals, p.heart, 41, 1f)
    Paint.branch(d, Offset(w * 0.02f, h * 0.0f), Offset(w * 0.16f, h * 0.17f), -0.12f, w * 0.016f, p.wood, p.petals, p.heart, 42, 0.8f)
    Paint.branch(d, Offset(w * 1.04f, h * 0.03f), Offset(w * 0.74f, h * 0.0f), -0.08f, w * 0.02f, p.wood, p.petals, p.heart, 44, 0.8f)
    Paint.blossomBush(d, Offset(w * 0.02f, h * 0.73f), w * 0.30f, h * 0.10f, p.petals, p.heart, 43)
}

// ---- Search: a snowy mountain at dusk, a pagoda among blossoms -------------------------------------------

private fun drawMountain(d: DrawScope, p: ScenePalette) {
    val w = d.size.width
    val h = d.size.height
    val horizon = h * 0.62f
    Paint.sky(d, listOf(0f to p.skyTop, 0.3f to p.skyHigh, 0.62f to p.skyMid, 0.88f to p.skyLow, 1f to p.horizon), 0f, horizon)
    Paint.stars(d, 26, Rect(0f, 0f, w, h * 0.2f), Color.White, 7)
    Paint.streaks(d, h * 0.42f, p.cloudLit.copy(alpha = 0.5f), 8, 7)
    Paint.cloud(d, Offset(w * 0.18f, h * 0.30f), w * 0.5f, h * 0.06f, p.cloudTop.copy(alpha = 0.7f), p.cloudLit, 9)
    // the mountain: shaded faces and a snow cap with a ragged edge, catching the last light on its left
    val peak = Offset(w * 0.53f, h * 0.24f)
    val baseY = horizon
    val left = Offset(w * 0.02f, baseY)
    val right = Offset(w * 1.02f, baseY)
    val body = androidx.compose.ui.graphics.Path().apply {
        moveTo(left.x, left.y)
        cubicTo(w * 0.25f, baseY - h * 0.06f, w * 0.43f, peak.y + h * 0.09f, peak.x - w * 0.035f, peak.y + h * 0.005f)
        lineTo(peak.x + w * 0.03f, peak.y)
        cubicTo(w * 0.64f, peak.y + h * 0.09f, w * 0.82f, baseY - h * 0.07f, right.x, right.y)
        close()
    }
    d.drawPath(body, Brush.verticalGradient(listOf(lerp(p.far, p.skyMid, 0.2f), p.mid), peak.y, baseY))
    val shade = androidx.compose.ui.graphics.Path().apply {
        moveTo(peak.x + w * 0.03f, peak.y)
        cubicTo(w * 0.64f, peak.y + h * 0.09f, w * 0.82f, baseY - h * 0.07f, right.x, right.y)
        lineTo(w * 0.62f, baseY)
        cubicTo(w * 0.60f, baseY - h * 0.1f, w * 0.57f, peak.y + h * 0.12f, peak.x + w * 0.03f, peak.y)
        close()
    }
    d.drawPath(shade, Color.Black.copy(alpha = 0.18f))
    fun cubic(a: Offset, b: Offset, c: Offset, e: Offset, t: Float): Offset {
        val u = 1 - t
        return Offset(u * u * u * a.x + 3 * u * u * t * b.x + 3 * u * t * t * c.x + t * t * t * e.x, u * u * u * a.y + 3 * u * u * t * b.y + 3 * u * t * t * c.y + t * t * t * e.y)
    }
    val lA = left; val lB = Offset(w * 0.25f, baseY - h * 0.06f); val lC = Offset(w * 0.43f, peak.y + h * 0.09f); val lD = Offset(peak.x - w * 0.035f, peak.y + h * 0.005f)
    val rA = Offset(peak.x + w * 0.03f, peak.y); val rB = Offset(w * 0.64f, peak.y + h * 0.09f); val rC = Offset(w * 0.82f, baseY - h * 0.07f); val rD = right
    val snowLine = peak.y + h * 0.11f
    val snow = androidx.compose.ui.graphics.Path().apply {
        // down the left edge from the summit, across with a ragged melt line, up the right edge
        moveTo(lD.x, lD.y)
        lineTo(rA.x, rA.y)
        for (k in 1..8) { val q = cubic(rA, rB, rC, rD, k * 0.03f); lineTo(q.x, q.y) }
        val end = cubic(rA, rB, rC, rD, 0.24f)
        lineTo(end.x, end.y)
        val start = cubic(lA, lB, lC, lD, 0.76f)
        val teeth = 9
        for (i in 1 until teeth) {
            val x = end.x + (start.x - end.x) * i / teeth
            val y = (end.y + (start.y - end.y) * i / teeth) - (if (i % 2 == 1) h * 0.03f else 0f) + h * 0.008f * sin(i * 1.7f)
            lineTo(x, y)
        }
        lineTo(start.x, start.y)
        for (k in 1..8) { val q = cubic(lA, lB, lC, lD, 0.76f + k * 0.03f); lineTo(q.x, q.y) }
        close()
    }
    d.drawPath(snow, Brush.linearGradient(listOf(Color(0xFFFFF4F8), lerp(Color(0xFFE9D9F2), p.skyMid, 0.25f)), Offset(peak.x - w * 0.15f, peak.y), Offset(peak.x + w * 0.18f, snowLine)))
    // the snow's shaded side
    d.drawPath(androidx.compose.ui.graphics.Path().apply {
        moveTo(rA.x, rA.y)
        for (k in 1..8) { val q = cubic(rA, rB, rC, rD, k * 0.03f); lineTo(q.x, q.y) }
        lineTo(peak.x + w * 0.035f, snowLine - h * 0.02f); close()
    }, Color(0xFF6E5A9C).copy(alpha = 0.3f))
    // mist, forested hills with the lights of a town, the lake
    d.drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.skyLow.copy(alpha = 0.45f), Color.Transparent), baseY - h * 0.08f, baseY + h * 0.02f), Offset(0f, baseY - h * 0.08f), Size(w, h * 0.1f))
    Paint.hills(d, baseY + h * 0.01f, h * 0.02f, p.mid, 51, waves = 3)
    Paint.treeline(d, baseY + h * 0.045f, h * 0.018f, lerp(p.mid, p.near, 0.5f), 52)
    Paint.stars(d, 40, Rect(w * 0.05f, baseY + h * 0.03f, w * 0.75f, baseY + h * 0.06f), p.lamp, 53)
    Paint.water(d, baseY + h * 0.07f, h, p.near, lerp(p.mid, p.skyMid, 0.35f), p.lamp, w * 0.84f, 54)
    // the pagoda on its rise, among blossom
    Paint.hills(d, h * 0.69f, h * 0.03f, p.near, 55, waves = 1, bottom = h * 0.76f)
    Paint.pagoda(d, Offset(w * 0.86f, h * 0.70f), h * 0.36f, 4, Color(0xFF3A2536), Color(0xFF1B1220), p.lamp)
    Paint.blossomBush(d, Offset(w * 0.98f, h * 0.62f), w * 0.30f, h * 0.10f, p.petals, p.heart, 56)
    Paint.blossomBush(d, Offset(w * 0.70f, h * 0.70f), w * 0.22f, h * 0.06f, p.petals, p.heart, 57)
    Paint.branch(d, Offset(-w * 0.06f, h * 0.03f), Offset(w * 0.38f, h * 0.08f), 0.12f, w * 0.028f, p.wood, p.petals, p.heart, 58, 1f)
    Paint.branch(d, Offset(w * 0.03f, -h * 0.01f), Offset(w * 0.12f, h * 0.20f), -0.14f, w * 0.018f, p.wood, p.petals, p.heart, 59, 0.9f)
}

/** the step boundaries every moving scene shares: clocks that wake together are drawn in one frame, not one frame each */
object SceneTick {
    const val StepMs = 50L
    fun untilNext(step: Long = StepMs): Long { val now = System.nanoTime() / 1_000_000L; return (step - now % step).coerceAtLeast(1L) }
}

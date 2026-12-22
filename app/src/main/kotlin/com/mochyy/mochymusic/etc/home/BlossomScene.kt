// BlossomScene.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.mochyy.mochymusic.etc.art.rememberSwayClock
import com.mochyy.mochymusic.etc.theme.LocalSongTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** which REPLAY scene: Home's evening blossom sky, or Search's mountain view */
enum class SceneKind { Home, Search }

/**
 * REPLAY 2.0's living backdrop for Home and Search: an evening sky, cherry blossom branches in the top corners and a
 * few petals drifting down; Search adds a distant snow-capped mountain and a pagoda's silhouette. Everything is drawn
 * from shapes (no bitmap to decode or keep in memory) and its colours come from the playing song, blended with REPLAY's
 * blossom pink, so a warm song gives a warm dusk and a blue one a cool night; they ease over four seconds when the song
 * changes.
 *
 * Cost: one Canvas. Only its draw phase repeats (nothing recomposes), at 24 steps a second, and only while the screen
 * is in front: [rememberSwayClock] stops when the app is in the background, halves under reduced motion and stops under
 * minimal motion, which leaves a still picture. Seven petals, no blur, no shader.
 */
@Composable
fun BlossomScene(kind: SceneKind, fadeTo: Color, modifier: Modifier = Modifier) {
    val theme = LocalSongTheme.current.value
    val blossom = Color(0xFFF2A7C3)
    val skyRaw by animateColorAsState(lerp(theme.primary, Color(0xFF7A5FA8), 0.45f), tween(4_000), label = "sceneSky")
    val glowRaw by animateColorAsState(lerp(theme.secondary, Color(0xFFF7B7A3), 0.5f), tween(4_000), label = "sceneGlow")
    val petal by animateColorAsState(lerp(blossom, theme.tertiary, 0.25f), tween(4_000), label = "scenePetal")
    val deepRaw by animateColorAsState(lerp(theme.deep, Color(0xFF15101F), 0.55f), tween(4_000), label = "sceneDeep")
    val clock = rememberSwayClock(periodMs = 18_000, fps = 24)
    val petals = remember { List(7) { i -> PetalSeed(x = (i * 0.137f + 0.07f) % 1f, phase = i / 7f, size = 0.8f + (i % 3) * 0.25f, spin = if (i % 2 == 0) 1f else -1f) } }

    // in a light theme the same scene is a pale morning, so dark text on it stays readable
    val light = fadeTo.luminance() > 0.5f
    val deep = if (light) lerp(deepRaw, fadeTo, 0.82f) else deepRaw
    val sky = if (light) lerp(skyRaw, Color.White, 0.55f) else skyRaw
    val glow = if (light) lerp(glowRaw, Color.White, 0.4f) else glowRaw

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val t = clock?.value ?: 0.35f

        // the sky: deep at the top, the song's colour through the middle, a warm glow on the horizon
        drawRect(Brush.verticalGradient(0f to deep, 0.45f to sky, 0.85f to glow.copy(alpha = 0.9f), 1f to deep))
        // a slow light that breathes on the horizon
        val breathe = 0.5f + 0.5f * sin(t * 2f * PI.toFloat())
        drawCircle(
            Brush.radialGradient(listOf(glow.copy(alpha = 0.35f + 0.12f * breathe), Color.Transparent), center = Offset(w * 0.68f, h * 0.72f), radius = w * 0.7f),
            radius = w * 0.7f, center = Offset(w * 0.68f, h * 0.72f),
        )

        if (kind == SceneKind.Search) {
            mountain(w, h, deep, sky)
            pagoda(w, h, deep)
        } else {
            hills(w, h, deep, sky)
        }

        // blossom in both top corners, its clusters swaying a little
        val sway = sin(t * 2f * PI.toFloat()) * 0.006f * w
        branch(start = Offset(-w * 0.02f, h * 0.02f), end = Offset(w * 0.34f + sway, h * 0.20f), petal, deep, w)
        branch(start = Offset(w * 1.02f, h * 0.06f), end = Offset(w * 0.74f - sway, h * 0.16f), petal, deep, w * 0.8f)

        // petals drifting down and across
        if (clock != null) {
            petals.forEach { p ->
                val fall = (t + p.phase) % 1f
                val x = (p.x + fall * 0.35f + 0.03f * sin((fall * 4f + p.phase) * 2f * PI.toFloat())) % 1f * w
                val y = (fall * 1.1f - 0.05f) * h
                val r = w * 0.011f * p.size
                rotate(degrees = fall * 360f * p.spin, pivot = Offset(x, y)) {
                    drawOval(petal.copy(alpha = 0.85f * (1f - fall * 0.5f)), topLeft = Offset(x - r, y - r * 0.6f), size = Size(r * 2f, r * 1.2f))
                }
            }
        }

        // the scene melts into the page below
        drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to fadeTo))
    }
}

private data class PetalSeed(val x: Float, val phase: Float, val size: Float, val spin: Float)

/** low rolling hills on the horizon (Home) */
private fun DrawScope.hills(w: Float, h: Float, deep: Color, sky: Color) {
    val far = Path().apply {
        moveTo(0f, h * 0.78f)
        cubicTo(w * 0.25f, h * 0.70f, w * 0.45f, h * 0.80f, w * 0.65f, h * 0.74f)
        cubicTo(w * 0.80f, h * 0.70f, w * 0.92f, h * 0.76f, w, h * 0.73f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(far, lerp(deep, sky, 0.35f).copy(alpha = 0.85f))
    val near = Path().apply {
        moveTo(0f, h * 0.86f)
        cubicTo(w * 0.3f, h * 0.80f, w * 0.6f, h * 0.90f, w, h * 0.83f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(near, deep)
}

/** a snow-capped mountain in the distance (Search) */
private fun DrawScope.mountain(w: Float, h: Float, deep: Color, sky: Color) {
    val peak = Offset(w * 0.56f, h * 0.40f)
    val body = Path().apply {
        moveTo(w * 0.05f, h * 0.82f)
        quadraticTo(w * 0.40f, h * 0.55f, peak.x - w * 0.05f, peak.y + h * 0.03f)
        lineTo(peak.x + w * 0.05f, peak.y + h * 0.03f)
        quadraticTo(w * 0.72f, h * 0.55f, w * 1.05f, h * 0.82f)
        close()
    }
    drawPath(body, lerp(deep, sky, 0.45f))
    val snow = Path().apply {
        moveTo(peak.x - w * 0.05f, peak.y + h * 0.03f)
        lineTo(peak.x + w * 0.05f, peak.y + h * 0.03f)
        lineTo(peak.x + w * 0.11f, peak.y + h * 0.11f)
        lineTo(peak.x + w * 0.05f, peak.y + h * 0.09f)
        lineTo(peak.x, peak.y + h * 0.12f)
        lineTo(peak.x - w * 0.05f, peak.y + h * 0.09f)
        lineTo(peak.x - w * 0.11f, peak.y + h * 0.11f)
        close()
    }
    drawPath(snow, Color.White.copy(alpha = 0.82f))
    hills(w, h, deep, sky)
}

/** a pagoda's silhouette on the right (Search) */
private fun DrawScope.pagoda(w: Float, h: Float, deep: Color) {
    val cx = w * 0.86f
    val base = h * 0.84f
    val tier = h * 0.075f
    for (i in 0 until 4) {
        val y = base - i * tier
        val half = w * (0.10f - i * 0.018f)
        val roof = Path().apply {
            moveTo(cx - half * 1.25f, y - tier * 0.55f)
            quadraticTo(cx, y - tier * 0.95f, cx + half * 1.25f, y - tier * 0.55f)
            lineTo(cx + half, y - tier * 0.4f)
            lineTo(cx - half, y - tier * 0.4f)
            close()
        }
        drawRect(deep, topLeft = Offset(cx - half * 0.7f, y - tier * 0.45f), size = Size(half * 1.4f, tier * 0.45f))
        drawPath(roof, deep)
        // one warm lit window per tier
        drawRect(Color(0xFFFFC98A).copy(alpha = 0.55f), topLeft = Offset(cx - half * 0.2f, y - tier * 0.36f), size = Size(half * 0.4f, tier * 0.22f))
    }
    drawLine(deep, Offset(cx, base - 4 * tier), Offset(cx, base - 4.9f * tier), strokeWidth = w * 0.006f)
}

/** a blossom branch from [start] to [end]: a dark bough with clusters of flowers along it */
private fun DrawScope.branch(start: Offset, end: Offset, petal: Color, deep: Color, reach: Float) {
    val mid = Offset((start.x + end.x) / 2f, (start.y + end.y) / 2f + reach * 0.03f)
    val bough = Path().apply {
        moveTo(start.x, start.y)
        quadraticTo(mid.x, mid.y + reach * 0.04f, end.x, end.y)
    }
    drawPath(bough, deep.copy(alpha = 0.9f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = reach * 0.012f))
    for (i in 0..6) {
        val f = 0.25f + i * 0.12f
        val p = Offset(start.x + (end.x - start.x) * f, start.y + (end.y - start.y) * f + reach * 0.02f * sin(i * 1.7f))
        val r = reach * (0.028f + 0.008f * cos(i * 2.3f))
        drawCircle(petal.copy(alpha = 0.55f), radius = r * 1.5f, center = p)
        for (k in 0 until 5) {
            val a = k / 5f * 2f * PI.toFloat() + i
            drawCircle(petal, radius = r * 0.55f, center = Offset(p.x + cos(a) * r * 0.7f, p.y + sin(a) * r * 0.7f))
        }
        drawCircle(Color.White.copy(alpha = 0.7f), radius = r * 0.22f, center = p)
    }
}

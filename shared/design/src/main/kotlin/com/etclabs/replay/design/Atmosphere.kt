// Atmosphere.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The playing song's colours, as each app extracts them from the artwork (cached per song by the app): its main
 * colour, a complementary one beside it, and a deep tint of it. With nothing playing, REPLAY's own twilight colours.
 */
@Immutable
data class SongColours(val primary: Color, val secondary: Color, val deep: Color) {
    /** the page under everything: a very dark tint of the song, dark enough that white text always reads */
    val page: Color get() = tone(deep, maxLight = 0.075f, satScale = 0.7f)
    /** the accent for buttons, progress and highlights: the song's colour made bright enough to glow on the page */
    val accent: Color get() = tone(primary, minLight = 0.62f, maxLight = 0.74f, minSat = 0.35f)
    /** the sky at the top of a scene: the song's colours, kept in the mid-dark range */
    val skyHigh: Color get() = tone(lerp(deep, primary, 0.45f), minLight = 0.16f, maxLight = 0.3f)
    val skyLow: Color get() = tone(lerp(primary, secondary, 0.5f), minLight = 0.34f, maxLight = 0.5f)

    companion object {
        val Replay = SongColours(Color(0xFFC88FB8), Color(0xFF8C7BD0), Color(0xFF1A1226))

        /** [c] with its lightness and saturation held inside the given range (its hue untouched) */
        fun tone(c: Color, minLight: Float = 0f, maxLight: Float = 1f, minSat: Float = 0f, satScale: Float = 1f): Color {
            val hsl = hsl(c)
            return fromHsl(hsl[0], (hsl[1] * satScale).coerceAtLeast(minSat).coerceAtMost(0.9f), hsl[2].coerceIn(minLight, maxLight))
        }

        fun hsl(c: Color): FloatArray {
            val r = c.red; val g = c.green; val b = c.blue
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val l = (mx + mn) / 2f
            if (mx == mn) return floatArrayOf(0f, 0f, l)
            val d = mx - mn
            val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
            val h = when (mx) { r -> ((g - b) / d + (if (g < b) 6 else 0)); g -> ((b - r) / d + 2); else -> ((r - g) / d + 4) } * 60f
            return floatArrayOf(h, s, l)
        }

        fun fromHsl(h: Float, s: Float, l: Float): Color {
            val c = (1f - kotlin.math.abs(2 * l - 1f)) * s
            val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
            val m = l - c / 2f
            val (r, g, b) = when ((h / 60f).toInt().mod(6)) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
            return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
        }
    }
}

enum class Vista { Home, Search }

/**
 * The atmosphere behind the top of Home and Search, in the playing song's colours: a soft colour field taken from the
 * song's own artwork ([artwork] draws it, tiny and stretched, which gives a natural blur at no cost), twilight light,
 * distant mountains in layers of haze (a lone snow-capped peak for Search, a long range for Home), a few out-of-focus
 * blossoms catching the light, and petals drifting down. Everything takes its colour from [colours]: a blue song
 * gives a blue dusk, a warm song a golden one, a dark song a dark evening.
 *
 * Light on small phones: the still layers are painted once per song into a picture; when the song changes the new one
 * fades in over the old (no repainting while colours move). Only the petals and a very slow drift of the colour field
 * move, both stopped when [animate] is off (reduced motion, background, scrolled away).
 */
@Composable
fun SongAtmosphere(
    colours: SongColours,
    vista: Vista,
    animate: Boolean,
    modifier: Modifier = Modifier,
    petalFps: Int = 30,
    artwork: (@Composable BoxScope.() -> Unit)? = null,
    /** below 1, the whole scene is see-through (each layer faded as it's drawn, no extra off-screen picture) (and has no solid page colour behind it), over a backdrop of the app's own */
    opacity: Float = 1f,
) {
    val page = colours.page
    // clipped to its box: the slow drift enlarges the colour field, which must never spill over the page
    Box(modifier.clipToBounds().then(if (opacity < 1f) Modifier.graphicsLayer { alpha = opacity; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha } else Modifier.background(page))) {
        Crossfade(colours, animationSpec = tween(1_100), label = "atmosphere") { c ->
            Box(Modifier.fillMaxSize().paintedOnce(0.5f) { drawSky(this, c) })
        }
        if (artwork != null) {
            // the song's own colours, as a soft field drifting very slowly over the sky
            val clock = rememberSceneClock(animate, periodMs = 40_000, fps = 15)
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val t = clock.value * 2f * Math.PI.toFloat()
                    alpha = 0.32f
                    scaleX = 1.25f + 0.05f * sin(t); scaleY = 1.25f + 0.05f * sin(t)
                    translationX = size.width * 0.04f * sin(t)
                },
                content = artwork,
            )
        }
        Crossfade(colours, animationSpec = tween(1_100), label = "vista") { c ->
            Box(Modifier.fillMaxSize().paintedOnce(0.5f) { drawVista(this, c, vista) })
        }
        val petal = lerp(Color(0xFFF6C9DA), colours.accent, 0.45f)
        Petals(listOf(petal, lerp(petal, Color.White, 0.3f), lerp(petal, colours.secondary, 0.3f)), animate, Modifier.fillMaxSize(), count = 7, fps = petalFps)
    }
}

/** the sky: the song's colours from dark at the top to its light near the horizon, a glow where the light is */
private fun drawSky(d: DrawScope, c: SongColours) = with(d) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(c.page, c.skyHigh, c.skyLow, c.skyHigh, c.page), 0f, h))
    val sun = Offset(w * 0.68f, h * 0.5f)
    val glow = SongColours.tone(lerp(c.secondary, Color.White, 0.35f), minLight = 0.6f, maxLight = 0.82f)
    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), glow.copy(alpha = 0.12f), Color.Transparent), sun, w * 0.6f), w * 0.6f, sun)
}

/** mountains in layers of haze, soft blossoms out of focus, the scene settling into the page at the bottom */
private fun drawVista(d: DrawScope, c: SongColours, vista: Vista) = with(d) {
    val w = size.width; val h = size.height
    val haze = SongColours.tone(lerp(c.skyLow, Color.White, 0.25f), minLight = 0.45f, maxLight = 0.7f)
    val far = lerp(SongColours.tone(lerp(c.primary, c.deep, 0.35f), minLight = 0.22f, maxLight = 0.36f), haze, 0.25f)
    val mid = SongColours.tone(lerp(c.deep, c.primary, 0.3f), minLight = 0.12f, maxLight = 0.2f)
    val near = SongColours.tone(c.deep, minLight = 0.06f, maxLight = 0.1f)
    val horizon = h * 0.66f
    if (vista == Vista.Search) {
        // a lone volcano-shaped peak (concave flanks, a flat summit), its snow fading down the slopes
        val peakY = h * 0.30f
        val heightOf = { fx: Float -> val dx = kotlin.math.abs(fx - 0.5f); (if (dx < 0.035f) 1f else kotlin.math.exp(-(dx - 0.035f) * 5.2f)) }
        val line = terrain(220, 0.06f, 11).mapIndexed { i, n -> val fx = i / 219f; heightOf(fx) * 0.96f + n * 0.04f * heightOf(fx) }
        val m = ridgePath(d, line, horizon, horizon - peakY)
        drawPath(m, Brush.verticalGradient(listOf(lerp(far, haze, 0.3f), far, lerp(far, mid, 0.4f)), peakY, horizon))
        clipPath(m) {
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.82f), lerp(haze, Color.White, 0.5f).copy(alpha = 0.45f), Color.Transparent), peakY, peakY + h * 0.13f))
            // the shaded side
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)), w * 0.5f, w * 0.75f))
        }
    } else {
        // a far range, its ridgeline irregular like real mountains, one summit taller than the rest
        val envelope = { fx: Float -> 0.55f + 0.45f * kotlin.math.exp(-((fx - 0.62f) * (fx - 0.62f)) / 0.02f) }
        val line = terrain(220, 0.55f, 3).mapIndexed { i, n -> envelope(i / 219f) * (0.45f + 0.55f * n) }
        val m = ridgePath(d, line, horizon, h * 0.26f)
        drawPath(m, Brush.verticalGradient(listOf(lerp(far, haze, 0.25f), far), horizon - h * 0.26f, horizon))
        clipPath(m) { drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), horizon - h * 0.26f, horizon - h * 0.16f)) }
    }
    // mist over the far range, then nearer ranges, each darker, lower and closer
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, haze.copy(alpha = 0.3f), Color.Transparent), horizon - h * 0.1f, horizon + h * 0.05f))
    drawPath(ridgePath(d, terrain(220, 0.5f, 5).map { 0.35f + 0.65f * it }, horizon + h * 0.07f, h * 0.11f), mid)
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, haze.copy(alpha = 0.14f), Color.Transparent), horizon + h * 0.02f, horizon + h * 0.1f))
    drawPath(ridgePath(d, terrain(220, 0.42f, 9).map { 0.4f + 0.6f * it }, horizon + h * 0.15f, h * 0.08f), near)
    // blossoms out of focus at the upper corners, lit by the song's colours
    val bloom = lerp(Color(0xFFF7C6D9), c.accent, 0.45f)
    val rnd = Random(vista.ordinal * 31 + 5)
    repeat(16) {
        val left = it % 2 == 0
        val cx = if (left) w * (rnd.nextFloat() * 0.3f) else w * (0.72f + rnd.nextFloat() * 0.3f)
        val cy = h * (rnd.nextFloat() * 0.22f)
        val r = w * (0.025f + rnd.nextFloat() * 0.05f)
        drawCircle(Brush.radialGradient(listOf(bloom.copy(alpha = 0.32f + rnd.nextFloat() * 0.2f), bloom.copy(alpha = 0f)), Offset(cx, cy), r), r, Offset(cx, cy))
    }
    // readable under the status bar and the heading; then into the page
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.32f), Color.Transparent), 0f, h * 0.18f))
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, c.page.copy(alpha = 0.8f), c.page), h * 0.7f, h))
}

/**
 * A natural ridgeline: [n] heights between 0 and 1 by midpoint displacement (each halving of the spacing adds detail
 * [roughness] times smaller), the way real mountain silhouettes look; the same [seed] always gives the same line.
 */
private fun terrain(n: Int, roughness: Float, seed: Int): List<Float> {
    val size = 257
    val v = FloatArray(size)
    val rnd = Random(seed)
    v[0] = rnd.nextFloat(); v[size - 1] = rnd.nextFloat()
    var step = size - 1
    var amp = 1f
    while (step > 1) {
        val half = step / 2
        var i = half
        while (i < size) { v[i] = (v[i - half] + v[i + half]) / 2f + (rnd.nextFloat() - 0.5f) * amp; i += step }
        step = half
        amp *= roughness
    }
    val mn = v.min(); val mx = v.max()
    return List(n) { k -> ((v[(k * (size - 1)) / (n - 1)] - mn) / (mx - mn + 1e-6f)) }
}

/** the filled silhouette of [line] (heights 0..1 across the width) standing on [baseY], [height] tall */
private fun ridgePath(d: DrawScope, line: List<Float>, baseY: Float, height: Float): Path = Path().apply {
    val w = d.size.width
    moveTo(0f, d.size.height)
    line.forEachIndexed { i, f -> lineTo(w * i / (line.size - 1), baseY - height * f) }
    lineTo(w, d.size.height)
    close()
}

@Suppress("unused")
private fun Color.argb() = toArgb()

@Suppress("unused")
private fun Color.isLight() = luminance() > 0.5f

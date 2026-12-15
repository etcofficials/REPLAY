// SongTheme.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel

/**
 * The colours REPLAY's screens take from the song playing: three that go together, and a deep one for the dark base.
 * Everything that glows (the aurora behind Home, the search bar's edge, the tiles, the profile ring, the mini player
 * and the bottom bar) reads the same animated [SongTheme], so they always agree and never animate against each other.
 */
@Immutable
data class SongTheme(val primary: Color, val secondary: Color, val tertiary: Color, val deep: Color)

object SongThemes {
    /** REPLAY's own violet, rose and peach: what shows when there's no artwork to take colours from */
    val Fallback = SongTheme(
        primary = Color(0xFFB07CFF), secondary = Color(0xFFFF6FB5), tertiary = Color(0xFFFFA574), deep = Color(0xFF140B22),
    )

    // palettes already worked out for a cover colour, so the same cover never recalculates
    private val cache = object : LinkedHashMap<Int, SongTheme>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, SongTheme>?) = size > 64
    }

    /**
     * A coherent palette from one cover colour (the colour REPLAY already reads from the artwork): the cover's own hue
     * brightened to glow on dark, a neighbour either side of it on the colour wheel, and a very dark tint of it.
     * Greys and near-blacks stay restrained (a barely tinted, calm palette) instead of inventing colour the cover
     * doesn't have. Lightness is held between 0.55 and 0.72 so glows and accents stay readable on the dark base.
     */
    fun of(seed: Color): SongTheme {
        val key = seed.toArgb()
        synchronized(cache) { cache[key] }?.let { return it }
        val hsl = rgbToHsl(key)
        val hue = hsl[0]
        val sat = hsl[1]
        val theme = if (sat < 0.12f || hsl[2] < 0.04f) {
            // a grey or black cover: cool, calm light, no made-up hue
            SongTheme(
                primary = lit(hue, 0.10f, 0.66f), secondary = lit(hue, 0.08f, 0.56f),
                tertiary = lit(hue, 0.06f, 0.74f), deep = hsl(hue, 0.10f, 0.07f),
            )
        } else {
            val s = sat.coerceIn(0.55f, 0.92f)
            SongTheme(
                primary = lit(hue, s, 0.64f),
                secondary = lit((hue - 30f + 360f) % 360f, s, 0.60f),
                tertiary = lit((hue + 32f) % 360f, (s * 0.95f).coerceAtMost(0.9f), 0.68f),
                deep = hsl(hue, (sat * 0.7f).coerceIn(0.35f, 0.6f), 0.08f),
            )
        }
        synchronized(cache) { cache[key] = theme }
        return theme
    }

    fun lerpTheme(a: SongTheme, b: SongTheme, t: Float) = SongTheme(
        lerp(a.primary, b.primary, t), lerp(a.secondary, b.secondary, t), lerp(a.tertiary, b.tertiary, t), lerp(a.deep, b.deep, t),
    )

    /** WCAG contrast of [color] on [background], for the tests that keep accents readable */
    fun contrast(color: Color, background: Color): Double =
        (luminance(color.toArgb()) + 0.05).let { a -> (luminance(background.toArgb()) + 0.05).let { b -> maxOf(a, b) / minOf(a, b) } }

    private fun luminance(argb: Int): Double {
        fun channel(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)
    }

    /** hue 0..360, saturation 0..1, lightness 0..1 */
    private fun rgbToHsl(argb: Int): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        val d = max - min
        if (d == 0f) return floatArrayOf(0f, 0f, l)
        val s = d / (1f - kotlin.math.abs(2f * l - 1f))
        val h = when (max) {
            r -> ((g - b) / d) % 6f
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        return floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
    }

    private val ReadableBase = Color(0xFF0B0A10)

    /** an accent that stays readable (contrast 4.5 or more) on the dark base: lightness is raised only as far as it must be */
    private fun lit(h: Float, s: Float, l: Float): Color {
        var x = l
        var c = hsl(h, s, x)
        while (contrast(c, ReadableBase) < 4.5 && x < 0.92f) { x += 0.02f; c = hsl(h, s, x) }
        return c
    }

    private fun hsl(h: Float, s: Float, l: Float): Color {
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r, g, b) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(r + m, g + m, b + m)
    }

    /** how long a new song's colours take to arrive: slow and fluid; none under minimal motion */
    fun transitionMs(motion: MotionLevel): Int = when (motion) {
        MotionLevel.Full -> 4_500
        MotionLevel.Reduced -> 1_800
        MotionLevel.Minimal -> 0
    }
}

/** the song's theme, one shared animated value; read it inside draw blocks so a colour change redraws, never recomposes */
val LocalSongTheme = staticCompositionLocalOf<State<SongTheme>> { mutableStateOf(SongThemes.Fallback) }

/**
 * The one animated [SongTheme]. When [seed] (the cover's colour, null without artwork) changes, the theme eases from
 * wherever it is now to the new palette, in one animation, so a change in the middle of another carries on smoothly
 * instead of jumping. Null falls back to REPLAY's own palette, also by easing.
 */
@Composable
fun rememberSongTheme(seed: Color?): State<SongTheme> {
    val motion = rememberMotionLevel()
    val target = remember(seed) { seed?.let { SongThemes.of(it) } ?: SongThemes.Fallback }
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    val shown = remember { derivedStateOf { SongThemes.lerpTheme(from, to, progress.value) } }
    LaunchedEffect(target, motion) {
        if (target == to && progress.value >= 1f) return@LaunchedEffect
        // start from what's on screen now, so a change during a change doesn't jump
        from = shown.value
        to = target
        progress.snapTo(0f)
        val ms = SongThemes.transitionMs(motion)
        if (ms == 0) progress.snapTo(1f) else progress.animateTo(1f, tween(ms, easing = FastOutSlowInEasing))
    }
    return shown
}

/**
 * The song's colours for the shared chrome edge (the bottom bar and the mini player draw it through drawChromeOutline,
 * which has no composition to read a local from). MainActivity sets [theme]; reading it inside a draw block makes the
 * edge follow the song's colours as they ease in.
 */
object ChromeGlow {
    @Volatile var theme: State<SongTheme>? = null
}

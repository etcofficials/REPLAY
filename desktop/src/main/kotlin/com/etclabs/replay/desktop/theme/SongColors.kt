// SongColors.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.window.WindowState
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.ui.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** the three colours REPLAY takes from the playing song's artwork, and a deep one for the background */
data class SongPalette(val primary: Color, val secondary: Color, val deep: Color)

/**
 * REPLAY 2.0's adaptive colours on Windows, the same idea as on Android: when a song starts, its artwork (already
 * decoded and cached for the player bar) is sampled once, off the UI thread, into a palette that Home, Now Playing and
 * Lyrics share. Palettes are kept per song, so going back to a song costs nothing; no artwork leaves REPLAY's colours.
 */
object SongColors {
    val Fallback = SongPalette(Color(0xFFE8789F), Color(0xFF7A5FA8), Color(0xFF15101F))
    private val cache = object : LinkedHashMap<String, SongPalette>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SongPalette>?) = size > 60
    }
    private val _palette = MutableStateFlow(Fallback)
    val palette: StateFlow<SongPalette> = _palette.asStateFlow()

    /** follows the player: call once from the app's root */
    @Composable
    fun Follow() {
        val index by Player.index.collectAsState()
        val queue by Player.queue.collectAsState()
        val url = queue.getOrNull(index)?.thumbnail
        LaunchedEffect(url) {
            if (url == null) { _palette.value = Fallback; return@LaunchedEffect }
            synchronized(cache) { cache[url] }?.let { _palette.value = it; return@LaunchedEffect }
            val bmp = Images.load(url) ?: return@LaunchedEffect
            val p = withContext(Dispatchers.Default) { runCatching { extract(bmp) }.getOrNull() } ?: Fallback
            synchronized(cache) { cache[url] = p }
            _palette.value = p
        }
    }

    /** the artwork's most colourful common hue, a second distinct one, and a dark base from the first */
    fun extract(bmp: ImageBitmap): SongPalette {
        val map = bmp.toPixelMap()
        val step = maxOf(1, minOf(map.width, map.height) / 48)
        // 24 hue buckets, weighted by saturation and by not being too dark or too bright
        val weight = DoubleArray(24)
        val r = DoubleArray(24); val g = DoubleArray(24); val b = DoubleArray(24)
        var y = 0
        while (y < map.height) {
            var x = 0
            while (x < map.width) {
                val c = map[x, y]
                val hsv = FloatArray(3)
                java.awt.Color.RGBtoHSB((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
                val w = hsv[1] * (1f - kotlin.math.abs(hsv[2] - 0.6f))
                if (w > 0.05f) {
                    val k = ((hsv[0] * 24).toInt()).coerceIn(0, 23)
                    weight[k] += w.toDouble(); r[k] += c.red * w; g[k] += c.green * w; b[k] += c.blue * w
                }
                x += step
            }
            y += step
        }
        val order = weight.indices.sortedByDescending { weight[it] }
        val top = order.first()
        if (weight[top] <= 0.0) return Fallback
        fun avg(k: Int) = Color((r[k] / weight[k]).toFloat().coerceIn(0f, 1f), (g[k] / weight[k]).toFloat().coerceIn(0f, 1f), (b[k] / weight[k]).toFloat().coerceIn(0f, 1f))
        val primary = brighten(avg(top))
        // the second colour: the strongest hue at least a quarter of the wheel away, else a shifted first
        val second = order.drop(1).firstOrNull { weight[it] > 0 && hueDistance(it, top) >= 4 }?.let { brighten(avg(it)) }
            ?: androidx.compose.ui.graphics.lerp(primary, Color(0xFF7A5FA8), 0.5f)
        val deep = androidx.compose.ui.graphics.lerp(primary, Color(0xFF0D0B12), 0.86f)
        return SongPalette(primary, second, deep)
    }

    private fun hueDistance(a: Int, b: Int): Int { val d = kotlin.math.abs(a - b); return minOf(d, 24 - d) }

    // readable on REPLAY's dark surfaces: lifted to at least 60% brightness, saturation kept
    private fun brighten(c: Color): Color {
        val hsv = FloatArray(3)
        java.awt.Color.RGBtoHSB((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
        val rgb = java.awt.Color.HSBtoRGB(hsv[0], hsv[1].coerceIn(0.35f, 0.85f), hsv[2].coerceAtLeast(0.62f))
        return Color(rgb or (0xFF shl 24))
    }
}

/**
 * The living backdrop of Home, Now Playing and Lyrics on Windows: soft pools of the song's colours that drift along
 * slow paths and cross-fade over four seconds when the song changes. 20 steps a second while REPLAY's window is in
 * front and not minimised; still when it isn't (and with reduced motion), so it costs nothing in the background.
 */
@Composable
fun SongAmbience(modifier: Modifier = Modifier, strength: Float = 1f, window: WindowState? = null) {
    val p by SongColors.palette.collectAsState()
    val primary by animateColorAsState(p.primary, tween(4_000), label = "ambPrimary")
    val secondary by animateColorAsState(p.secondary, tween(4_000), label = "ambSecondary")
    val clock = remember { mutableFloatStateOf(0f) }
    val minimized = window?.isMinimized == true
    // the colours drift over 28 s, so four small steps a second look as smooth as twenty and cost a fifth; they rest
    // while the window is in the background
    val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(minimized, focused) {
        if (minimized || !focused || com.etclabs.replay.desktop.data.Settings.getBool("reduceMotion", false)) return@LaunchedEffect
        val start = System.nanoTime() - (clock.floatValue * 28_000L * 1_000_000L).toLong()
        while (isActive) {
            clock.floatValue = (((System.nanoTime() - start) / 1_000_000L) % 28_000L) / 28_000f
            // on the scenes' shared step boundaries: when petals are falling, these steps land in their frames
            delay(com.etclabs.replay.design.SceneTick.untilNext(250))
        }
    }
    Canvas(modifier) {
        val t = clock.floatValue * 2f * PI.toFloat()
        val w = size.width; val h = size.height
        fun pool(c: Color, a: Float, cx: Float, cy: Float, rad: Float) {
            val o = Offset(cx, cy)
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a * strength), Color.Transparent), center = o, radius = rad), radius = rad, center = o)
        }
        pool(primary, 0.26f, w * (0.78f + 0.06f * sin(t)), h * (0.05f + 0.04f * cos(t)), w * 0.55f)
        pool(secondary, 0.18f, w * (0.12f + 0.07f * cos(t + 2f)), h * (0.35f + 0.06f * sin(t + 2f)), w * 0.5f)
        pool(primary, 0.10f, w * (0.55f + 0.08f * sin(t + 4f)), h * (0.85f + 0.04f * cos(t + 4f)), w * 0.45f)
    }
}

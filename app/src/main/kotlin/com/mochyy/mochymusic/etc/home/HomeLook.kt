// HomeLook.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.perf.rememberMotionLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.etc.art.rememberSwayClock
import com.mochyy.mochymusic.etc.theme.LocalSongTheme
import com.mochyy.mochymusic.etc.theme.SongTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Home's lighting. Everything here reads the one shared, animated SongTheme inside draw blocks (so a new song's colours
 * ease in without recomposing anything) and any slow motion comes from rememberSwayClock, which ticks at a low fixed
 * rate, stops while the screen isn't in front and stays still under minimal motion. No blur, no shaders: gradients and
 * strokes only.
 */

/**
 * The aurora behind Home: a dark base tinted by the song, three large soft pools of its colours drifting slowly, and
 * two ribbons of light sweeping across the top like the reference. Twelve steps a second is plenty for a 40-second
 * drift and costs a fraction of drawing every frame.
 */
@Composable
fun HomeAurora(modifier: Modifier = Modifier) {
    val theme = LocalSongTheme.current
    val clock = rememberSwayClock(periodMs = 40_000, fps = 10)
    Canvas(modifier.graphicsLayer { }) {
        val t = theme.value
        val phase = (clock?.value ?: 0.25f) * 2f * PI.toFloat()
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(t.deep.copy(alpha = 0.95f), t.deep.copy(alpha = 0.35f), Color.Transparent), endY = h * 0.85f))
        pool(t.primary, 0.34f, Offset(w * (0.80f + 0.08f * sin(phase)), h * (0.06f + 0.03f * cos(phase))), w * 0.95f)
        pool(t.secondary, 0.26f, Offset(w * (0.10f + 0.07f * cos(phase + 2f)), h * (0.28f + 0.04f * sin(phase + 2f))), w * 0.85f)
        pool(t.tertiary, 0.15f, Offset(w * (0.68f + 0.08f * sin(phase + 4f)), h * (0.60f + 0.03f * cos(phase + 4f))), w * 0.75f)
        ribbon(t, y0 = h * 0.16f, y1 = h * 0.07f, bend = h * 0.07f, phase = phase, width = 26.dp.toPx(), strength = 1f)
        ribbon(t, y0 = h * 0.23f, y1 = h * 0.15f, bend = h * 0.05f, phase = phase + 2.4f, width = 18.dp.toPx(), strength = 0.7f)
    }
}

private fun DrawScope.pool(color: Color, alpha: Float, center: Offset, radius: Float) {
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center = center, radius = radius), radius = radius, center = center)
}

// a wide curve of light: stacked strokes, each narrower and brighter, so its edges are soft without any blur
private fun DrawScope.ribbon(t: SongTheme, y0: Float, y1: Float, bend: Float, phase: Float, width: Float, strength: Float) {
    val w = size.width
    val sway = sin(phase) * bend
    val path = Path().apply {
        moveTo(-w * 0.1f, y0 + sway)
        cubicTo(w * 0.25f, y0 - bend + sway, w * 0.6f, y1 + bend - sway, w * 1.1f, y1 - sway)
    }
    val edge = Brush.horizontalGradient(
        listOf(Color.Transparent, t.secondary.copy(alpha = 0.5f), t.primary.copy(alpha = 0.9f), t.tertiary.copy(alpha = 0.55f), Color.Transparent),
    )
    drawPath(path, edge, alpha = 0.05f * strength, style = Stroke(width * 2.6f, cap = StrokeCap.Round))
    drawPath(path, edge, alpha = 0.08f * strength, style = Stroke(width * 1.5f, cap = StrokeCap.Round))
    drawPath(path, edge, alpha = 0.14f * strength, style = Stroke(width * 0.7f, cap = StrokeCap.Round))
    drawPath(path, edge, alpha = 0.55f * strength, style = Stroke(1.6f, cap = StrokeCap.Round))
}

/**
 * A glowing edge in the song's colours around a rounded shape (the search bar, the shortcut tiles): a bright hairline
 * with a soft halo. [drift] moves the colours slowly along the edge; [glow] scales the halo (a press brightens it).
 * Put it before the clip so the halo can fall outside the shape.
 */
@Composable
fun Modifier.songEdge(radius: Dp, width: Dp = 1.2.dp, glow: Float = 1f, drift: Boolean = false, alpha: Float = 0.85f, phase: Float = 0f): Modifier {
    val theme = LocalSongTheme.current
    val clock = if (drift) rememberLightClock() else null
    // its own layer: when the light moves only this shape is redrawn, not the whole screen behind the glass bars
    return graphicsLayer { }.drawWithContent {
        drawContent()
        val t = theme.value
        val shift = (((clock?.value ?: 0f) + phase) % 1f) * size.width * 2f
        val brush = Brush.linearGradient(
            colors = listOf(t.primary, t.secondary, t.tertiary, t.primary),
            start = Offset(-shift, 0f), end = Offset(size.width - shift, size.height * 0.2f), tileMode = TileMode.Mirror,
        )
        val corner = CornerRadius(radius.toPx())
        if (glow > 0f) {
            drawRoundRect(brush, cornerRadius = corner, style = Stroke(width.toPx() * 6f), alpha = 0.08f * glow)
            drawRoundRect(brush, cornerRadius = corner, style = Stroke(width.toPx() * 3f), alpha = 0.14f * glow)
        }
        drawRoundRect(brush, cornerRadius = corner, style = Stroke(width.toPx()), alpha = alpha)
    }
}

/** a thin ring of the song's colours turning slowly around a circle (the profile picture), with a soft halo */
@Composable
fun Modifier.songRing(width: Dp = 2.dp): Modifier {
    val theme = LocalSongTheme.current
    val clock = rememberLightClock()
    return graphicsLayer { }.drawWithContent {
        drawContent()
        val t = theme.value
        val brush = Brush.sweepGradient(listOf(t.primary, t.secondary, t.tertiary, t.primary))
        rotate((clock?.value ?: 0f) * 360f) {
            drawCircle(brush, style = Stroke(width.toPx() * 4f), alpha = 0.14f)
            drawCircle(brush, style = Stroke(width.toPx()), alpha = 0.95f)
        }
    }
}

/**
 * A band of light that crosses the logo now and then (a second and a half in every seven). It is painted only where the
 * logo already has pixels (SrcAtop in its own layer), so the artwork itself, its lettering and its proportions are never
 * touched: the light just travels over it.
 */
@Composable
fun Modifier.logoLightSweep(): Modifier = lightSweep()

/**
 * The same travelling light over anything already drawn (the logo, the name): [sweepMs] of light every [intervalMs],
 * starting [offsetMs] in. Nothing ticks between sweeps, and a sweep moves with the display (smooth) for just that moment.
 */
@Composable
fun Modifier.lightSweep(intervalMs: Long = 7_000L, sweepMs: Long = 1_500L, offsetMs: Long = 0L, strength: Float = 0.85f): Modifier {
    val progress = rememberSweepProgress(intervalMs, sweepMs, offsetMs)
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val p = progress?.value ?: return@drawWithContent
        if (p < 0f) return@drawWithContent
        val band = size.width * 0.32f
        val x = -band + p * (size.width + band * 2f)
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = strength), Color.Transparent),
                start = Offset(x, 0f), end = Offset(x + band, size.height * 0.7f),
            ),
            blendMode = BlendMode.SrcAtop,
        )
    }
}

/** -1 while resting, 0..1 across a sweep; null when motion should stay still. Frames are requested only during a sweep. */
@Composable
private fun rememberSweepProgress(intervalMs: Long, sweepMs: Long, offsetMs: Long): State<Float>? {
    val motion = rememberMotionLevel()
    var resumed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val progress = remember { mutableFloatStateOf(-1f) }
    val running = motion != MotionLevel.Minimal && resumed
    androidx.compose.runtime.LaunchedEffect(running) {
        if (!running) { progress.floatValue = -1f; return@LaunchedEffect }
        while (true) {
            val now = android.os.SystemClock.uptimeMillis()
            val into = (now - offsetMs).mod(intervalMs)
            if (into >= sweepMs) {
                progress.floatValue = -1f
                delay(intervalMs - into)
                continue
            }
            val start = now - into
            while (true) {
                val elapsed = android.os.SystemClock.uptimeMillis() - start
                if (elapsed >= sweepMs) break
                progress.floatValue = elapsed / sweepMs.toFloat()
                androidx.compose.runtime.withFrameNanos { }
            }
            progress.floatValue = -1f
        }
    }
    return if (running) progress else null
}

/**
 * One clock for all the slow edge lights (search bar, tiles, profile ring): 0..1 over sixteen seconds at about twelve steps a
 * second. It only runs while something on screen is reading it, and rests when the app is in the background.
 */
/**
 * How often Home's moving parts step (the petals and the light on the edges), on one shared grid so they draw in the
 * same frames. On phones with 4 GB of RAM or less (Android's own low-RAM flag, or the memory it reports) they step 12
 * times a second instead of 20: they keep moving, with about 40 % fewer frames for a slower graphics chip to draw.
 */
object HomeMotion {
    @Volatile var lowEnd: Boolean = false
        private set
    fun detect(context: android.content.Context) {
        val am = context.getSystemService(android.app.ActivityManager::class.java) ?: return
        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        lowEnd = am.isLowRamDevice || info.totalMem <= 4_400L * 1024 * 1024
    }
    val fps: Int get() = if (lowEnd) 12 else 20
    val stepMs: Long get() = 1_000L / fps
}

private object LightClock {
    private val StepMs: Long get() = HomeMotion.stepMs
    private const val PeriodMs = 16_000L
    val phase = mutableFloatStateOf(0f)
    private var users = 0
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun acquire() {
        users++
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                phase.floatValue = ((System.nanoTime() / 1_000_000L) % PeriodMs) / PeriodMs.toFloat()
                // on the scenes' shared step (Home's petals): one frame for both, not a second stream of frames for the edge light
                delay(com.etclabs.replay.design.SceneTick.untilNext(StepMs))
            }
        }
    }

    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) { job?.cancel(); job = null }
    }
}

@Composable
private fun rememberLightClock(): State<Float>? {
    val motion = rememberMotionLevel()
    val on = motion == MotionLevel.Full
    LifecycleResumeEffect(on) {
        if (on) LightClock.acquire()
        onPauseOrDispose { if (on) LightClock.release() }
    }
    return if (on) LightClock.phase else null
}

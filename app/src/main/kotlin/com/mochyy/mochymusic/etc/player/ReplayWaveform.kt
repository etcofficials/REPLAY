// ReplayWaveform.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.LocalPlayerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

internal const val Bins = 48

/** the shape over a song: its real loudness when ETC knows it, and whether that's real */
internal class WaveShape(val levels: FloatArray, val real: Boolean, val bpm: Float?)

/**
 * The line above REPLAY's seek bar. When the song has been analysed (the crossmix analysis Mochy already keeps on
 * disk), it's the song's real loudness from start to end and it moves at the song's own tempo. Otherwise it's a
 * plain decorative shape picked from the song's id, so every song still looks like itself, and nothing pretends to
 * be frequency data. It only animates while the player is open and the music is playing, at about 30 frames a
 * second, and only redraws itself.
 */
@Composable
fun ReplayWaveform(
    fraction: () -> Float,
    playing: Boolean,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalPlayerConnection.current == null) return
    val shape = rememberWaveShape()

    // a new song's line grows out of the last one rather than jumping
    val shown = remember { mutableStateOf(FloatArray(Bins) { 0.2f }) }
    val from = remember { mutableStateOf(FloatArray(Bins) { 0.2f }) }
    val morph = remember { Animatable(1f) }
    LaunchedEffect(shape) {
        val next = shape?.levels ?: return@LaunchedEffect
        from.value = mix(from.value, shown.value, morph.value)
        shown.value = next
        morph.snapTo(0f)
        morph.animateTo(1f, tween(durationMillis = 700, easing = FastOutSlowInEasing))
    }

    // the motion: a slow swell at the song's tempo when it's known, still when paused or out of sight
    val phase = remember { mutableFloatStateOf(0f) }
    val bpm = shape?.bpm
    val motion by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.etc.EtcWaveformMotionKey, true)
    LaunchedEffect(playing, active, bpm, motion) {
        if (!playing || !active || !motion) return@LaunchedEffect
        val radiansPerSecond = if (bpm != null && bpm in 50f..220f) (bpm / 60f) * PI.toFloat() else 1.8f
        var last = withFrameNanos { it }
        while (true) {
            // sleeps between steps, so a 120 Hz screen isn't woken four times for every step that's drawn
            kotlinx.coroutines.delay(MotionStepMs)
            val now = withFrameNanos { it }
            phase.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f) * radiansPerSecond
            last = now
        }
    }

    val path = remember { Path() }
    val levels = remember { FloatArray(Bins) }
    Spacer(
        // its own layer, so its steps redraw only the line and not the player round it
        modifier = modifier.graphicsLayer().drawBehind {
            mixInto(levels, from.value, shown.value, morph.value)
            val top = 2.dp.toPx()
            val base = size.height - 1.dp.toPx()
            val swell = phase.floatValue
            path.reset()
            var px = 0f
            var py = 0f
            for (i in 0 until Bins) {
                val x = size.width * i / (Bins - 1)
                val motion = 0.82f + 0.18f * sin(swell + i * 0.42f)
                val y = base - (base - top) * levels[i] * motion
                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    // through the midpoints, so the line stays smooth
                    path.quadraticTo(px, py, (px + x) / 2f, (py + y) / 2f)
                    if (i == Bins - 1) path.lineTo(x, y)
                }
                px = x
                py = y
            }
            val played = (fraction().coerceIn(0f, 1f)) * size.width
            drawPath(path, Color.White.copy(alpha = 0.16f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            clipRect(right = played) {
                drawPath(path, accent.copy(alpha = 0.22f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(
                    path,
                    Brush.horizontalGradient(listOf(accent, Color.White), startX = 0f, endX = played.coerceAtLeast(1f)),
                    style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            if (played > 0f) {
                val i = ((played / size.width) * (Bins - 1)).toInt().coerceIn(0, Bins - 1)
                val y = base - (base - top) * levels[i] * (0.82f + 0.18f * sin(swell + i * 0.42f))
                drawCircle(Color.White.copy(alpha = 0.9f), radius = 2.dp.toPx(), center = Offset(played, y))
            }
        },
    )
}

// about 30 steps a second
private const val MotionStepMs = 28L

/** the playing song's shape, read off the main thread from the analysis Mochy keeps on disk, once per song */
@Composable
internal fun rememberWaveShape(): WaveShape? {
    val connection = LocalPlayerConnection.current ?: return null
    val metadata by connection.mediaMetadata.collectAsState()
    val id = metadata?.id
    val shape by produceState(initialValue = null as WaveShape?, id) {
        value = if (id == null) null else withContext(Dispatchers.IO) { shapeFor(id, connection.cachedTrackAnalysis(id)) }
    }
    return shape
}

internal fun mix(a: FloatArray, b: FloatArray, t: Float): FloatArray =
    FloatArray(Bins) { i -> a[i] + (b[i] - a[i]) * t }

// the same, into an array kept for drawing, so a frame allocates nothing
internal fun mixInto(out: FloatArray, a: FloatArray, b: FloatArray, t: Float) {
    for (i in 0 until Bins) out[i] = a[i] + (b[i] - a[i]) * t
}

private fun shapeFor(id: String, analysis: com.mochyy.mochymusic.crossmix.TrackAnalysis?): WaveShape {
    val energy = analysis?.energy
    if (energy != null && energy.size >= 8) {
        // the song's real loudness, one value a second, averaged into the line's points and scaled to its loudest part
        val out = FloatArray(Bins) { i ->
            val start = i * energy.size / Bins
            val end = ((i + 1) * energy.size / Bins).coerceAtLeast(start + 1).coerceAtMost(energy.size)
            var sum = 0f
            for (k in start until end) sum += energy[k]
            sum / (end - start)
        }
        val peak = out.maxOrNull()?.takeIf { it > 0f } ?: 1f
        for (i in out.indices) out[i] = (0.12f + 0.88f * (out[i] / peak)).coerceIn(0f, 1f)
        return WaveShape(out, real = true, bpm = analysis.bpm?.takeIf { analysis.bpmConfidence >= 0.35f })
    }
    // no analysis: a few soft swells placed by the song's id, the same every time for the same song
    val random = Random(id.hashCode())
    val bumps = List(5) { Triple(random.nextFloat(), 0.35f + 0.65f * random.nextFloat(), 0.05f + 0.08f * random.nextFloat()) }
    val out = FloatArray(Bins) { i ->
        val x = i / (Bins - 1f)
        val v = bumps.fold(0f) { acc, (at, height, width) -> acc + height * exp(-((x - at) * (x - at)) / (2 * width * width)) }
        (0.14f + 0.7f * v).coerceIn(0f, 1f)
    }
    return WaveShape(out, real = false, bpm = analysis?.bpm?.takeIf { analysis.bpmConfidence >= 0.35f })
}

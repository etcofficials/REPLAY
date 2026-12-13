// ReplayPlayer.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.mochyy.mochymusic.etc.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalAppContentObscured
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.FlagshipTransportLayout
import com.mochyy.mochymusic.modules.skin.SheetKind
import com.mochyy.mochymusic.playback.audio.AudioSpectrum
import com.mochyy.mochymusic.ui.player.flagship.AmbientBackdrop
import com.mochyy.mochymusic.ui.player.flagship.AmbientColors
import com.mochyy.mochymusic.ui.player.flagship.FlagshipTransportRow
import com.mochyy.mochymusic.ui.player.flagship.FollowPicture
import com.mochyy.mochymusic.ui.player.flagship.GridSide
import com.mochyy.mochymusic.ui.player.flagship.ReplayTransportLook
import com.mochyy.mochymusic.ui.player.flagship.ToneAccent
import com.mochyy.mochymusic.ui.player.flagship.ToneDeep
import com.mochyy.mochymusic.ui.player.flagship.ToneGrid
import com.mochyy.mochymusic.ui.player.flagship.downscaledLayer
import com.mochyy.mochymusic.ui.player.flagship.rememberAmbientClock
import com.mochyy.mochymusic.ui.player.flagship.rememberAmbientColors
import com.mochyy.mochymusic.ui.player.styles.LivePosition
import com.mochyy.mochymusic.ui.player.styles.LocalStyleCovered
import com.mochyy.mochymusic.ui.player.styles.LocalStyleInteractive
import com.mochyy.mochymusic.ui.player.styles.StyleActions
import com.mochyy.mochymusic.ui.player.styles.StyleFrame
import com.mochyy.mochymusic.ui.player.styles.StyleLyrics
import com.mochyy.mochymusic.ui.player.styles.StyleSongs
import com.mochyy.mochymusic.ui.player.styles.rememberDurationMs
import com.mochyy.mochymusic.ui.player.styles.rememberLivePosition
import com.mochyy.mochymusic.ui.player.styles.rememberPlayedSeconds
import com.mochyy.mochymusic.ui.player.styles.rememberStyleCarousel
import com.mochyy.mochymusic.ui.player.styles.rememberStyleShowing
import com.mochyy.mochymusic.ui.player.styles.rememberStyleTones
import com.mochyy.mochymusic.ui.player.styles.rememberStyleTrack
import com.mochyy.mochymusic.ui.player.styles.styleInsets
import com.mochyy.mochymusic.ui.player.styles.whileStyleInteractive
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

// ---- type ---------------------------------------------------------------------------------------

// the song title's high-contrast serif from the design; Playfair Display is a variable font, its weight set here
private val TitleFont = FontFamily(
    Font(R.font.playfair_display, FontWeight.Normal),
    Font(
        R.font.playfair_display,
        FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
)

private val Ink = Color(0xFFF4F1F8)
private val InkSoft = Color(0xFFF4F1F8).copy(alpha = 0.72f)
private val Violet = Color(0xFFA07BFF)

// ---- palette ------------------------------------------------------------------------------------

/**
 * The colours REPLAY's player takes from the song's artwork: the most colourful tone as the primary, a second one far
 * round the colour wheel as its complement (or a neighbour when the picture has only one hue), and a light accent
 * between them. A picture without colour gets charcoal and silver. Worked out from the tones Mochy's ambient
 * backdrop already reads and caches per picture, so no picture is analysed twice.
 */
@Immutable
internal class ReplayPalette(val primary: Color, val secondary: Color, val accent: Color, val deep: Color)

private fun hslColor(h: Float, s: Float, l: Float): Color =
    Color(ColorUtils.HSLToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))))

private fun hueDistance(a: Float, b: Float): Float {
    val d = abs(a - b) % 360f
    return if (d > 180f) 360f - d else d
}

// halfway from a to b the short way round
private fun hueBetween(a: Float, b: Float): Float {
    var d = b - a
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return a + d / 2f
}

internal fun paletteOf(colors: AmbientColors): ReplayPalette {
    val count = GridSide * GridSide + 1
    val hue = FloatArray(count)
    val sat = FloatArray(count)
    val light = FloatArray(count)
    val hsl = FloatArray(3)
    for (i in 0 until count) {
        val c = if (i < GridSide * GridSide) colors.tone(ToneGrid + i) else colors.tone(ToneAccent)
        ColorUtils.colorToHSL(c.toArgb(), hsl)
        hue[i] = hsl[0]
        sat[i] = hsl[1]
        light[i] = hsl[2]
    }
    val deep = colors.tone(ToneDeep)
    var p = 0
    var best = -1f
    for (i in 0 until count) {
        val score = sat[i] * (0.4f + 0.6f * (1f - abs(light[i] - 0.45f) * 2f).coerceIn(0f, 1f))
        if (score > best) {
            best = score
            p = i
        }
    }
    if (sat[p] < 0.14f) {
        // no real colour in the picture: charcoal and silver
        return ReplayPalette(
            primary = Color(0xFFB9BFC7),
            secondary = Color(0xFF737980),
            accent = Color(0xFFF1F3F6),
            deep = deep,
        )
    }
    var q = -1
    var qBest = 0f
    for (i in 0 until count) {
        val d = hueDistance(hue[i], hue[p]) / 180f
        val score = sat[i] * d
        if (d > 0.14f && sat[i] > 0.12f && score > qBest) {
            qBest = score
            q = i
        }
    }
    val primaryHue = hue[p]
    val secondaryHue = if (q >= 0) hue[q] else primaryHue + 38f
    val secondarySat = if (q >= 0) sat[q] else sat[p]
    return ReplayPalette(
        primary = hslColor(primaryHue, (sat[p] * 1.3f).coerceIn(0.5f, 0.85f), 0.58f),
        secondary = hslColor(secondaryHue, (secondarySat * 1.3f).coerceIn(0.45f, 0.85f), 0.56f),
        accent = hslColor(hueBetween(primaryHue, secondaryHue), 0.86f, 0.72f),
        deep = deep,
    )
}

// ---- live sound ---------------------------------------------------------------------------------

/**
 * The music's spectrum as it's heard, from Mochy's own analyser in the audio path (it only works while something
 * reads it). [liveness] says how much of what's drawn is that real sound: 0 when there's none (paused, a format it
 * can't read, audio offload on), so the timeline shows the song's shape instead and never pretends.
 */
@Stable
internal class ReplayPulse {
    val target = FloatArray(AudioSpectrum.Bands)
    private val bands = FloatArray(AudioSpectrum.Bands)
    private var live = 0f
    private var low = 0f
    val frame = mutableLongStateOf(0L)

    fun bands(): FloatArray {
        frame.longValue
        return bands
    }

    fun liveness(): Float {
        frame.longValue
        return live
    }

    /** the low end, 0 to 1, for the glows */
    fun level(): Float {
        frame.longValue
        return low * live
    }

    fun step(heard: Boolean, dt: Float) {
        if (!heard) java.util.Arrays.fill(target, 0f)
        val rise = 1f - exp(-dt * 22f)
        val fall = 1f - exp(-dt * 7f)
        for (i in bands.indices) {
            val t = target[i]
            bands[i] += (t - bands[i]) * (if (t > bands[i]) rise else fall)
        }
        live += ((if (heard) 1f else 0f) - live) * (1f - exp(-dt * 4f))
        var sum = 0f
        for (i in 0 until 6) sum += bands[i]
        low += (sum / 6f - low) * (1f - exp(-dt * 12f))
    }

    fun settled(): Boolean = live < 0.01f && bands.all { it < 0.01f }

    fun clear() {
        java.util.Arrays.fill(bands, 0f)
        java.util.Arrays.fill(target, 0f)
        live = 0f
        low = 0f
        frame.longValue++
    }
}

// one loop for everything that follows the sound, only while the player shows and the music plays, at most about 60
// steps a second whatever the screen's rate, and it stops by itself once a pause has settled
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun rememberReplayPulse(enabled: Boolean, stepMs: Long = PulseStepMs): ReplayPulse {
    val pulse = remember { ReplayPulse() }
    val connection = LocalPlayerConnection.current
    val showing = rememberStyleShowing()
    val playing = connection?.isPlaying?.collectAsState()?.value == true
    LaunchedEffect(enabled, playing, connection, stepMs) {
        if (!enabled || connection == null) {
            pulse.clear()
            return@LaunchedEffect
        }
        snapshotFlow { showing() }.collectLatest { shown ->
            if (!shown) {
                pulse.clear()
                return@collectLatest
            }
            var last = 0L
            while (true) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0.001f, 0.1f)
                last = now
                val spectrum = connection.service.spectrumOf(connection.player)
                val heard = playing && spectrum != null && spectrum.read(connection.player.currentPosition, pulse.target)
                val wasSettled = pulse.settled()
                pulse.step(heard, dt)
                if (!playing && pulse.settled()) {
                    pulse.frame.longValue = now
                    break
                }
                if (!heard && wasSettled) {
                    // nothing to hear (audio offload, a format the analyser can't read): nothing is redrawn, and it
                    // only looks again twice a second
                    last = 0L
                    delay(IdleCheckMs)
                    continue
                }
                pulse.frame.longValue = now
                delay(stepMs)
            }
        }
    }
    return pulse
}

private const val PulseStepMs = 12L
private const val IdleCheckMs = 500L

// ---- the style ----------------------------------------------------------------------------------

/**
 * REPLAY's own player, after ETC Labs' design: the REPLAY wordmark and "by ETC Labs" between close and more, the
 * Playing / Lyrics / Details tabs, the cover lit at its edges on a record, the title in a serif with the format and the
 * like and playlist buttons, the timeline with the live spectrum over it, the compact controls, the output / equalizer /
 * speed / sleep row and the Up Next panel, all over the song's own moving colours. Every button opens Mochy's real
 * sheet or page for it.
 */
@Composable
fun ReplayPlayerStyle(actions: StyleActions, modifier: Modifier = Modifier, preview: Boolean = false) {
    val tones = rememberStyleTones()
    val track = rememberStyleTrack()
    val carousel = rememberStyleCarousel(preview)
    val showing = rememberStyleShowing()
    val obscured = LocalAppContentObscured.current
    // Battery Saver or a warm phone steps the effects half as often; a hot phone (or animations off) rests them
    val motionLevel = com.mochyy.mochymusic.etc.perf.rememberMotionLevel()
    val running by remember(preview, motionLevel) {
        derivedStateOf { !preview && showing() && !obscured.value && motionLevel != com.mochyy.mochymusic.etc.perf.MotionLevel.Minimal }
    }
    val connection = LocalPlayerConnection.current
    val playing = connection?.isPlaying?.collectAsState()?.value == true
    // everything keeps moving while paused, at 15 steps a second instead of 30, so a paused player left open costs half
    val reduced = motionLevel == com.mochyy.mochymusic.etc.perf.MotionLevel.Reduced
    val clock = rememberAmbientClock(running = running, paceMillis = (if (playing) 30L else 62L) * (if (reduced) 2 else 1))
    val colors = rememberAmbientColors()
    FollowPicture(colors, track.artwork)
    val paletteState = remember(colors) { derivedStateOf { paletteOf(colors) } }
    val palette: () -> ReplayPalette = remember(paletteState) { { paletteState.value } }
    val motion by com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.etc.EtcWaveformMotionKey, true)
    val pulse = rememberReplayPulse(
        enabled = !preview && motion && motionLevel != com.mochyy.mochymusic.etc.perf.MotionLevel.Minimal,
        stepMs = if (reduced) 33L else PulseStepMs,
    )
    val position = rememberLivePosition(animated = !preview)

    val transportLook = remember(palette, clock, pulse) {
        ReplayTransportLook(
            accent = { palette().primary },
            secondary = { palette().secondary },
            time = clock,
            level = pulse::level,
        )
    }

    StyleFrame(
        preview, modifier, tones,
        background = { ReplayBackdrop(colors, palette, clock, pulse) },
    ) { landscape, _, _ ->
        val insets = styleInsets(landscape)
        // the Lyrics tab opens REPLAY's own lyrics page over the player; back, or the chevron, returns to Playing
        var lyricsOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        val tabs = rememberTabState(actions, onLyrics = { lyricsOpen = true }, lyricsOpen = { lyricsOpen })
        androidx.activity.compose.BackHandler(enabled = lyricsOpen) { lyricsOpen = false }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight
            val lyricsShown by androidx.compose.animation.core.animateFloatAsState(if (lyricsOpen) 1f else 0f, tween(320), label = "lyricsPage")
            if (lyricsShown > 0.01f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = lyricsShown }) {
                    ReplayLyricsPage(
                        actions = actions,
                        palette = palette,
                        position = position,
                        pulse = pulse,
                        transportLook = transportLook,
                        topInset = insets.top,
                        bottomInset = insets.bottom,
                        onClose = { lyricsOpen = false },
                    )
                }
            }
            if (lyricsShown > 0.99f) {
                // the player under the lyrics page isn't drawn while it's covered
            } else if (!landscape) {
                // what everything but the cover needs, so the cover takes the rest, up to 70% of the width
                val fixed = insets.top + 46.dp + 10.dp + 40.dp + 94.dp + 82.dp + 92.dp + 48.dp + UpNextHeight + 24.dp + insets.bottom + 40.dp
                val art = minOf(w * 0.70f, h - fixed).coerceIn(150.dp, 360.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - lyricsShown }
                        .padding(top = insets.top + 6.dp, bottom = insets.bottom + UpNextHeight + 22.dp),
                ) {
                    ReplayHeader(onClose = actions.onClose, onMore = { openMenu(actions) })
                    Spacer(Modifier.height(10.dp))
                    ReplayTabs(tabs, palette, Modifier.fillMaxWidth(0.84f).widthIn(max = 420.dp))
                    Spacer(Modifier.weight(1f))
                    ReplayArtwork(
                        carousel = carousel, url = track.artwork, size = art, palette = palette, clock = clock,
                        playing = playing, pulse = pulse, onTap = { actions.onOpenSheet?.invoke(SheetKind.SongDetails) },
                    )
                    Spacer(Modifier.weight(1f))
                    ReplaySongInfo(
                        carousel = carousel, palette = palette, clock = clock, playing = playing, actions = actions,
                        modifier = Modifier.padding(horizontal = 26.dp),
                    )
                    Spacer(Modifier.weight(0.5f))
                    ReplayTimeline(
                        position = position, pulse = pulse, palette = palette, clock = clock, motion = motion,
                        playing = playing, modifier = Modifier.padding(horizontal = 28.dp),
                    )
                    Spacer(Modifier.weight(0.5f))
                    FlagshipTransportRow(
                        layout = FlagshipTransportLayout.REPLAY,
                        replayLook = transportLook,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                    Spacer(Modifier.weight(0.4f))
                    ReplayUtilityRow(actions, palette, Modifier.padding(horizontal = 30.dp))
                }
                ReplayUpNext(
                    palette = palette,
                    actions = actions,
                    fullHeight = h * 0.76f,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 560.dp)
                        .graphicsLayer { alpha = 1f - lyricsShown }
                        .padding(start = 14.dp, end = 14.dp, bottom = insets.bottom + 12.dp),
                )
            } else {
                // sideways: the cover and the tabs on the left, everything else on the right
                val art = minOf(h * 0.62f, w * 0.34f).coerceAtLeast(120.dp)
                Row(Modifier.fillMaxSize().padding(start = insets.start, end = insets.end)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.weight(0.45f).fillMaxHeight(),
                    ) {
                        ReplayArtwork(
                            carousel = carousel, url = track.artwork, size = art, palette = palette, clock = clock,
                            playing = playing, pulse = pulse, onTap = { actions.onOpenSheet?.invoke(SheetKind.SongDetails) },
                        )
                        Spacer(Modifier.height(14.dp))
                        ReplayTabs(tabs, palette, Modifier.fillMaxWidth(0.8f))
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(0.55f).fillMaxHeight().padding(top = 10.dp, bottom = insets.bottom + 8.dp),
                    ) {
                        ReplayHeader(onClose = actions.onClose, onMore = { openMenu(actions) })
                        Spacer(Modifier.weight(1f))
                        ReplaySongInfo(
                            carousel = carousel, palette = palette, clock = clock, playing = playing, actions = actions,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        Spacer(Modifier.weight(0.6f))
                        ReplayTimeline(
                            position = position, pulse = pulse, palette = palette, clock = clock, motion = motion,
                            playing = playing, modifier = Modifier.padding(horizontal = 22.dp),
                        )
                        Spacer(Modifier.weight(0.6f))
                        FlagshipTransportRow(layout = FlagshipTransportLayout.REPLAY, replayLook = transportLook, compact = true)
                        Spacer(Modifier.weight(0.4f))
                        ReplayUtilityRow(actions, palette, Modifier.padding(horizontal = 24.dp), queue = true)
                    }
                }
            }
        }
    }
}

private fun openMenu(actions: StyleActions) {
    val sheet = actions.onOpenSheet
    if (sheet != null) sheet(SheetKind.PlayerMenu) else actions.onOtherMenu()
}

// ---- background ---------------------------------------------------------------------------------

// Mochy's moving artwork colours (one shared shader, drawn at a quarter size, 30 steps a second), two soft pools of the
// palette drifting over them and swelling a little with the low end when the sound can be read, and a veil that keeps
// the text readable; the pools are soft, so they're drawn at a quarter size too
@Composable
private fun ReplayBackdrop(colors: AmbientColors, palette: () -> ReplayPalette, clock: () -> Float, pulse: ReplayPulse) {
    // two full-screen layers in all: Mochy's backdrop (which paints every pixel, so nothing is drawn under it), and the
    // palette's pools with the readability veil in one quarter-size layer over it
    Box(Modifier.fillMaxSize()) {
        AmbientBackdrop(colors = colors, time = clock, modifier = Modifier.fillMaxSize())
        val step by remember { derivedStateOf { floor(clock() * 30f) } }
        val veil = remember {
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.46f),
                0.22f to Color.Black.copy(alpha = 0.14f),
                0.55f to Color.Black.copy(alpha = 0.22f),
                1f to Color.Black.copy(alpha = 0.72f),
            )
        }
        Spacer(
            Modifier
                .fillMaxSize()
                .downscaledLayer()
                .drawBehind {
                    val p = palette()
                    val t = step / 30f * (2f * PI.toFloat() / 100f)
                    val lift = pulse.level()
                    val r = size.maxDimension * 0.62f
                    val a = Offset(size.width * (0.22f + 0.1f * sin(t * 3f)), size.height * (0.28f + 0.06f * cos(t * 2f)))
                    val b = Offset(size.width * (0.82f + 0.08f * cos(t * 4f + 1f)), size.height * (0.72f + 0.07f * sin(t * 3f + 2f)))
                    drawCircle(
                        Brush.radialGradient(listOf(p.primary.copy(alpha = 0.26f + 0.12f * lift), Color.Transparent), center = a, radius = r),
                        radius = r, center = a,
                    )
                    drawCircle(
                        Brush.radialGradient(listOf(p.secondary.copy(alpha = 0.22f + 0.1f * lift), Color.Transparent), center = b, radius = r),
                        radius = r, center = b,
                    )
                    drawRect(veil)
                },
        )
    }
}

// ---- header -------------------------------------------------------------------------------------

@Composable
private fun ReplayHeader(onClose: () -> Unit, onMore: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 16.dp),
    ) {
        GlassSquareButton(R.drawable.expand_more, stringResource(R.string.etc_player_collapse), onClose)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
            ReplayWordmark(Modifier.height(17.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.etc_by_etc_labs),
                color = Ink.copy(alpha = 0.8f),
                style = TextStyle(fontSize = 10.sp, letterSpacing = 0.3.em, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        GlassSquareButton(R.drawable.more_horiz, stringResource(R.string.etc_player_more), onMore)
    }
}

@Composable
private fun GlassSquareButton(icon: Int, description: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.55f, stiffness = 700f), label = "glassPress")
    val shape = RoundedCornerShape(13.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 42.dp, height = 36.dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.05f))))
                .border(1.dp, Color.White.copy(alpha = 0.13f), shape),
        ) {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Ink),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * The REPLAY wordmark as the design draws it: thin geometric strokes, a spineless E, and the A as the logo's play
 * triangle with its lower edge lit violet. Drawn, not typed, so it looks the same on every phone.
 */
@Composable
fun ReplayWordmark(modifier: Modifier = Modifier, color: Color = Ink, lit: Color = Violet) {
    Spacer(
        modifier
            .aspectRatio(WordmarkAspect)
            .drawWithCache {
                val h = size.height
                val stroke = h * StrokeRatio
                val u = h - stroke
                val inset = stroke / 2f
                val main = Path()
                val edge = Path()
                var x0 = inset
                fun p(x: Float, y: Float) = Offset(x0 + x * u, inset + y * u)
                fun Path.m(x: Float, y: Float) = p(x, y).let { moveTo(it.x, it.y) }
                fun Path.l(x: Float, y: Float) = p(x, y).let { lineTo(it.x, it.y) }
                fun Path.q(cx: Float, cy: Float, x: Float, y: Float) {
                    val c = p(cx, cy)
                    val e = p(x, y)
                    quadraticTo(c.x, c.y, e.x, e.y)
                }
                // R
                main.m(0f, 1f); main.l(0f, 0f); main.l(0.46f, 0f); main.q(0.64f, 0f, 0.64f, 0.18f); main.l(0.64f, 0.32f)
                main.q(0.64f, 0.5f, 0.46f, 0.5f); main.l(0f, 0.5f); main.m(0.3f, 0.5f); main.l(0.64f, 1f)
                x0 += (0.64f + Gap) * u
                // E, without its spine
                main.m(0f, 0f); main.l(0.56f, 0f); main.m(0.08f, 0.5f); main.l(0.5f, 0.5f); main.m(0f, 1f); main.l(0.56f, 1f)
                x0 += (0.56f + Gap) * u
                // P
                main.m(0f, 1f); main.l(0f, 0f); main.l(0.44f, 0f); main.q(0.62f, 0f, 0.62f, 0.18f); main.l(0.62f, 0.34f)
                main.q(0.62f, 0.52f, 0.44f, 0.52f); main.l(0f, 0.52f)
                x0 += (0.62f + Gap) * u
                // L
                main.m(0f, 0f); main.l(0f, 1f); main.l(0.52f, 1f)
                x0 += (0.52f + Gap) * u
                // A, the play triangle: its spine and upper edge white, its lower edge lit
                main.m(0f, 1f); main.l(0f, 0f); main.l(0.74f, 0.5f)
                edge.m(0.74f, 0.5f); edge.l(0f, 1f)
                x0 += (0.74f + Gap) * u
                // Y
                main.m(0f, 0f); main.l(0.33f, 0.5f); main.l(0.66f, 0f); main.m(0.33f, 0.5f); main.l(0.33f, 1f)
                val style = Stroke(width = stroke, cap = StrokeCap.Butt, join = StrokeJoin.Miter)
                onDrawBehind {
                    drawPath(main, color, style = style)
                    drawPath(edge, lit, style = style)
                }
            },
    )
}

private const val Gap = 0.46f
private const val StrokeRatio = 0.1f
private const val WordmarkAspect = (0.64f + 0.56f + 0.62f + 0.52f + 0.74f + 0.66f + 5 * Gap) * (1f - StrokeRatio) + StrokeRatio

// ---- tabs ---------------------------------------------------------------------------------------

@Stable
private class TabState(val onSelect: (Int) -> Unit) {
    var selected by mutableIntStateOf(0)
}

// Playing is the player itself; Lyrics opens the lyrics page over it and Details the song's details, and the pill
// slides back to Playing when they close
@Composable
private fun rememberTabState(actions: StyleActions, onLyrics: () -> Unit, lyricsOpen: () -> Boolean): TabState {
    val state = remember(actions) {
        TabState { index ->
            when (index) {
                1 -> onLyrics()
                2 -> actions.onOpenSheet?.invoke(SheetKind.SongDetails)
            }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.selected to lyricsOpen() }.collectLatest { (selected, open) ->
            when {
                // the lyrics page shows Lyrics lit while it's up, Playing again once it closes
                open -> state.selected = 1
                selected == 1 -> state.selected = 0
                selected == 2 -> {
                    // the details sheet doesn't cover the player, so it's given a moment
                    delay(700L)
                    state.selected = 0
                }
            }
        }
    }
    return state
}

@Composable
private fun ReplayTabs(state: TabState, palette: () -> ReplayPalette, modifier: Modifier = Modifier) {
    val labels = listOf(
        Triple(R.drawable.graphic_eq, R.string.etc_tab_playing, 0),
        Triple(R.drawable.lyrics, R.string.etc_tab_lyrics, 1),
        Triple(R.drawable.info, R.string.etc_tab_details, 2),
    )
    val slide by animateFloatAsState(
        targetValue = state.selected.toFloat(),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "replayTab",
    )
    val pill = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(pill)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.11f), pill)
            .graphicsLayer()
            .drawBehind {
                // the selected segment: lighter glass with the song's colour glowing along its foot
                val seg = size.width / 3f
                val inset = 3.dp.toPx()
                val left = seg * slide + inset
                val r = (size.height - inset * 2) / 2f
                val p = palette()
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.08f))),
                    topLeft = Offset(left, inset),
                    size = Size(seg - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(r, r),
                )
                drawRoundRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, p.primary.copy(alpha = 0.9f), Color.Transparent),
                        startX = left, endX = left + seg - inset * 2,
                    ),
                    topLeft = Offset(left + r * 0.6f, size.height - inset - 2.dp.toPx()),
                    size = Size(seg - inset * 2 - r * 1.2f, 1.5.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx()),
                )
            },
    ) {
        Row(Modifier.fillMaxSize()) {
            for ((icon, label, index) in labels) {
                val chosen = state.selected == index
                val text = stringResource(label)
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(indication = null, interactionSource = null) {
                            state.selected = index
                            state.onSelect(index)
                        }
                        .semantics {
                            contentDescription = text
                            role = Role.Tab
                        },
                ) {
                    Image(
                        painter = painterResource(icon),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(if (chosen) Ink else InkSoft),
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = text,
                        color = if (chosen) Ink else InkSoft,
                        style = TextStyle(fontSize = 14.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ---- artwork ------------------------------------------------------------------------------------

// the cover, rounded, inside one continuous living light: an organic outline all the way round it that breathes and
// slowly ripples, coloured by an unbroken band of the song's palette that turns round the frame, pulsing gently and
// swelling with the bass where the sound can be read; behind it a dark record whose rim carries the same turning light
@Composable
private fun ReplayArtwork(
    carousel: com.mochyy.mochymusic.ui.player.SongCarousel?,
    url: String?,
    size: Dp,
    palette: () -> ReplayPalette,
    clock: () -> Float,
    playing: Boolean,
    pulse: ReplayPulse,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val px = with(density) { size.roundToPx() }.coerceIn(256, 1200)
    val corner = size * 0.1f
    val shape = RoundedCornerShape(corner)
    val light = remember { LivingLight() }
    // the record is centred differently, so it keeps its own shader rather than rebuilding a shared one every frame
    val recordLight = remember { LivingLight() }
    val record = size * 1.3f
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().height(size + 16.dp),
    ) {
        // every moving part has a layer of its own, so its redraw re-records only itself, not the whole player
        Spacer(
            Modifier
                .size(record)
                .graphicsLayer()
                .drawBehind { drawRecord(palette(), recordLight, clock(), artHeight = size.toPx()) },
        )
        // the glow, under the picture: only its outer half shows, so it reads as light coming off the cover's edge
        Spacer(
            Modifier
                .size(size)
                .graphicsLayer()
                .drawBehind { drawLivingEdge(palette(), light, corner.toPx(), clock(), pulse.level(), playing) },
        )
        Box(
            Modifier
                .size(size)
                .clip(shape)
                .clickable(indication = null, interactionSource = null, onClick = onTap),
        ) {
            com.mochyy.mochymusic.ui.player.CarouselCrossfade(
                carousel = carousel,
                fallbackUrl = url,
                modifier = Modifier.fillMaxSize(),
            ) { picture ->
                AsyncImage(
                    model = picture?.resize(px, px),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().background(Color(0xFF16141C)),
                )
            }
        }
        // the bright rim over the picture's edge, carrying the same turning colours
        Spacer(
            Modifier
                .size(size)
                .graphicsLayer()
                .drawBehind {
                    val r = corner.toPx()
                    drawRoundRect(
                        light.brush(palette(), center, clock()),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 1.5.dp.toPx()),
                        alpha = 0.9f,
                    )
                },
        )
    }
}

/**
 * What the living light keeps between frames, so drawing it allocates nothing: the frame's outline sampled evenly
 * all the way round (points and outward normals, rebuilt only when the size changes), the path it's drawn with, and
 * one sweep shader of the palette that's turned by its matrix each frame (rebuilt only when the colours change).
 */
private class LivingLight {
    private var forW = -1f
    private var forH = -1f
    private var forR = -1f
    private var xs = FloatArray(0)
    private var ys = FloatArray(0)
    private var nxs = FloatArray(0)
    private var nys = FloatArray(0)
    val path = Path()

    private var shaderFor: ReplayPalette? = null
    private var shaderCx = 0f
    private var shaderCy = 0f
    private var shader: android.graphics.SweepGradient? = null
    private var shaderBrush: androidx.compose.ui.graphics.ShaderBrush? = null
    private val matrix = android.graphics.Matrix()

    /** an unbroken band of the palette, turning round [center] about 14 degrees a second */
    fun brush(p: ReplayPalette, center: Offset, time: Float): Brush {
        if (shaderFor !== p || shaderCx != center.x || shaderCy != center.y || shader == null) {
            val colors = intArrayOf(
                p.primary.toArgb(), p.accent.toArgb(), p.secondary.toArgb(),
                lerp(p.secondary, p.primary, 0.5f).toArgb(), p.primary.toArgb(),
            )
            val made = android.graphics.SweepGradient(center.x, center.y, colors, null)
            shader = made
            shaderBrush = androidx.compose.ui.graphics.ShaderBrush(made)
            shaderFor = p
            shaderCx = center.x
            shaderCy = center.y
        }
        matrix.setRotate((time * 14f) % 360f, center.x, center.y)
        shader?.setLocalMatrix(matrix)
        return shaderBrush!!
    }

    fun outline(w: Float, h: Float, r: Float) {
        if (w == forW && h == forH && r == forR) return
        forW = w
        forH = h
        forR = r
        val n = ContourPoints
        xs = FloatArray(n)
        ys = FloatArray(n)
        nxs = FloatArray(n)
        nys = FloatArray(n)
        val straightW = (w - 2 * r).coerceAtLeast(0f)
        val straightH = (h - 2 * r).coerceAtLeast(0f)
        val arc = (PI.toFloat() / 2f) * r
        val total = 2 * straightW + 2 * straightH + 4 * arc
        for (i in 0 until n) {
            var d = total * i / n
            // walk round from the top edge clockwise: edge, corner, edge, corner...
            fun corner(cx: Float, cy: Float, from: Float) {
                val a = from + (d / arc.coerceAtLeast(0.0001f)) * (PI.toFloat() / 2f)
                nxs[i] = cos(a)
                nys[i] = sin(a)
                xs[i] = cx + r * nxs[i]
                ys[i] = cy + r * nys[i]
            }
            when {
                d < straightW -> { xs[i] = r + d; ys[i] = 0f; nxs[i] = 0f; nys[i] = -1f }
                (d - straightW).also { d = it } < arc -> corner(w - r, r, -PI.toFloat() / 2f)
                (d - arc).also { d = it } < straightH -> { xs[i] = w; ys[i] = r + d; nxs[i] = 1f; nys[i] = 0f }
                (d - straightH).also { d = it } < arc -> corner(w - r, h - r, 0f)
                (d - arc).also { d = it } < straightW -> { xs[i] = w - r - d; ys[i] = h; nxs[i] = 0f; nys[i] = 1f }
                (d - straightW).also { d = it } < arc -> corner(r, h - r, PI.toFloat() / 2f)
                (d - arc).also { d = it } < straightH -> { xs[i] = 0f; ys[i] = h - r - d; nxs[i] = -1f; nys[i] = 0f }
                else -> { d -= straightH; corner(r, r, PI.toFloat()) }
            }
        }
    }

    /** the outline pushed out by [base] plus a slow ripple; the ripple's waves fit the frame a whole number of times, so it has no seam */
    fun ripple(base: Float, amplitude: Float, time: Float) {
        path.reset()
        val n = xs.size
        if (n == 0) return
        val tau = 2f * PI.toFloat()
        for (i in 0..n) {
            val k = i % n
            val s = k / n.toFloat()
            val wave = 0.55f * sin(s * tau * 3f + time * 0.8f) +
                0.3f * sin(s * tau * 5f - time * 1.3f + 1.7f) +
                0.15f * sin(s * tau * 2f + time * 0.5f)
            val off = base + amplitude * wave
            val x = xs[k] + nxs[k] * off
            val y = ys[k] + nys[k] * off
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }
}

private const val ContourPoints = 144

private fun DrawScope.drawLivingEdge(p: ReplayPalette, light: LivingLight, radius: Float, time: Float, level: Float, playing: Boolean) {
    light.outline(size.width, size.height, radius)
    // breathing a little faster and fuller while the music plays, and swelling with the bass when it can be heard
    val breath = 0.5f + 0.5f * sin(time * (if (playing) 1.7f else 0.9f))
    val strength = (0.78f + 0.22f * breath) * (1f + 0.5f * level)
    light.ripple(base = 1.5.dp.toPx(), amplitude = (2.4f + 2.6f * level).dp.toPx(), time = time)
    val brush = light.brush(p, center, time)
    val style = { width: Float -> Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    // widening, fainter strokes of the same continuous outline: a soft glow with no blur pass
    drawPath(light.path, brush, alpha = (0.10f * strength).coerceAtMost(1f), style = style(26.dp.toPx()))
    drawPath(light.path, brush, alpha = (0.16f * strength).coerceAtMost(1f), style = style(16.dp.toPx()))
    drawPath(light.path, brush, alpha = (0.26f * strength).coerceAtMost(1f), style = style(9.dp.toPx()))
    drawPath(light.path, brush, alpha = (0.55f * strength).coerceAtMost(1f), style = style(3.5.dp.toPx()))
}

private fun DrawScope.drawRecord(p: ReplayPalette, light: LivingLight, time: Float, artHeight: Float) {
    val r = size.minDimension / 2f
    val c = center
    // the record's body shows only beside the cover, so only that band is filled
    clipRect(top = c.y - artHeight * 0.42f, bottom = c.y + artHeight * 0.42f) {
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFF1A1820), Color(0xFF0C0B10), Color(0xFF15131B)), center = c, radius = r),
            radius = r, center = c,
        )
        // grooves
        var gr = r * 0.97f
        while (gr > r * 0.72f) {
            drawCircle(Color.White.copy(alpha = 0.035f), radius = gr, center = c, style = Stroke(width = 0.8.dp.toPx()))
            gr -= 3.2.dp.toPx()
        }
        drawCircle(
            Brush.radialGradient(listOf(Color.Transparent, p.primary.copy(alpha = 0.18f)), center = c, radius = r),
            radius = r, center = c,
        )
    }
    // the rim: one unbroken ring of the same turning colours, a soft halo and a fine line
    val brush = light.brush(p, c, time)
    drawCircle(brush, radius = r - 2.dp.toPx(), center = c, alpha = 0.18f, style = Stroke(width = 7.dp.toPx()))
    drawCircle(brush, radius = r - 2.dp.toPx(), center = c, alpha = 0.6f, style = Stroke(width = 1.6.dp.toPx()))
}

// ---- song info ----------------------------------------------------------------------------------

@Composable
private fun ReplaySongInfo(
    carousel: com.mochyy.mochymusic.ui.player.SongCarousel?,
    palette: () -> ReplayPalette,
    clock: () -> Float,
    playing: Boolean,
    actions: StyleActions,
    modifier: Modifier = Modifier,
) {
    val connection = LocalPlayerConnection.current
    val info = connection?.uiState?.trackInfo?.collectAsState()?.value
    val track = rememberStyleTrack()
    val quality = rememberQualityText(info?.mediaId)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) {
            StyleSongs(carousel, track, StyleLyrics(null, emptyList())) { song, slot ->
                Column(slot) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = song.track.title,
                            color = Ink,
                            style = TextStyle(fontFamily = TitleFont, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 32.sp),
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false).basicMarquee(),
                        )
                        Spacer(Modifier.width(10.dp))
                        PlayingBars(palette, clock, playing)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = song.track.artist,
                        color = InkSoft,
                        style = TextStyle(fontSize = 16.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        LikeButton(liked = info?.liked == true, palette = palette) { connection?.toggleLike() }
        Spacer(Modifier.width(10.dp))
        GlassCircleButton(R.drawable.playlist_add, stringResource(R.string.etc_add_to_playlist)) {
            actions.onOpenSheet?.invoke(SheetKind.AddToPlaylist)
        }
    }
    if (quality != null) {
        Row(modifier.fillMaxWidth().padding(top = 8.dp)) { QualityChip(quality, palette) }
    } else {
        Spacer(Modifier.height(8.dp + 26.dp))
    }
}

// what the song is actually playing as, the way Mochy's own badge finds out: the decoder's format and the stream's
// bitrate (or the sample rate when there's no bitrate). Nothing until it's known; nothing is guessed
@Composable
private fun rememberQualityText(mediaId: String?): String? {
    val connection = LocalPlayerConnection.current ?: return null
    if (mediaId.isNullOrEmpty()) return null
    val text by remember(mediaId, connection) {
        combine(connection.service.streamFacts, connection.database.format(mediaId)) { facts, format ->
            val live = facts[mediaId]
            live?.describe(format?.takeIf { !live.fromModule })?.replace(" · ", " ")
        }
    }.collectAsState(initial = null)
    return text
}

@Composable
private fun QualityChip(text: String, palette: () -> ReplayPalette) {
    val pill = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(26.dp)
            .clip(pill)
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), pill)
            .padding(horizontal = 11.dp),
    ) {
        Spacer(
            Modifier
                .size(width = 12.dp, height = 12.dp)
                .drawBehind {
                    val p = palette()
                    val heights = floatArrayOf(0.45f, 0.9f, 0.6f, 1f, 0.5f)
                    val bw = size.width / 9f
                    for (i in heights.indices) {
                        val bh = size.height * heights[i]
                        drawLine(
                            lerp(p.primary, p.accent, i / 4f),
                            Offset(bw * (1 + i * 2) - bw / 2f, (size.height - bh) / 2f),
                            Offset(bw * (1 + i * 2) - bw / 2f, (size.height + bh) / 2f),
                            strokeWidth = bw,
                            cap = StrokeCap.Round,
                        )
                    }
                },
        )
        Spacer(Modifier.width(7.dp))
        Text(text = text, color = InkSoft, style = TextStyle(fontSize = 12.sp, letterSpacing = 0.02.em), maxLines = 1)
    }
}

// four little bars beside the title that dance while the song plays, from the backdrop's clock, still when paused
@Composable
private fun PlayingBars(palette: () -> ReplayPalette, clock: () -> Float, playing: Boolean) {
    val held = remember { floatArrayOf(0f) }
    Spacer(
        Modifier
            .size(width = 18.dp, height = 18.dp)
            .graphicsLayer()
            .drawBehind {
                if (playing) held[0] = clock()
                val t = held[0]
                val p = palette()
                val bw = size.width / 7f
                for (i in 0 until 4) {
                    val level = if (playing) 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (5.1f + i * 1.7f) + i * 1.3f)) else if (i % 2 == 0) 0.3f else 0.45f
                    val bh = size.height * level
                    val x = bw * (1 + i * 2) - bw / 2f
                    drawLine(
                        lerp(p.primary, p.accent, i / 3f),
                        Offset(x, (size.height - bh) / 2f),
                        Offset(x, (size.height + bh) / 2f),
                        strokeWidth = bw,
                        cap = StrokeCap.Round,
                    )
                }
            },
    )
}

@Composable
private fun LikeButton(liked: Boolean, palette: () -> ReplayPalette, onClick: () -> Unit) {
    val lit by animateFloatAsState(if (liked) 1f else 0f, tween(260, easing = FastOutSlowInEasing), label = "replayLike")
    val pop = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(liked) {
        if (first) {
            first = false
            return@LaunchedEffect
        }
        pop.snapTo(0.78f)
        pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 520f))
    }
    val description = stringResource(if (liked) R.string.etc_unlike else R.string.etc_like)
    val warm = Color(0xFFFF9A8B)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(50.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
            .clickable(indication = null, interactionSource = null, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .drawBehind {
                val p = palette()
                val glowColor = lerp(warm, p.secondary, 0.35f)
                drawCircle(
                    Brush.radialGradient(listOf(glowColor.copy(alpha = 0.45f * lit), Color.Transparent), radius = size.minDimension * 0.75f),
                    radius = size.minDimension * 0.75f,
                )
                drawCircle(
                    Brush.radialGradient(
                        listOf(lerp(Color.White.copy(alpha = 0.1f), glowColor.copy(alpha = 0.42f), lit), Color.White.copy(alpha = 0.05f)),
                    ),
                    radius = size.minDimension / 2f - 2.dp.toPx(),
                )
                drawCircle(
                    Color.White.copy(alpha = 0.14f + 0.2f * lit),
                    radius = size.minDimension / 2f - 2.dp.toPx(),
                    style = Stroke(width = 1.dp.toPx()),
                )
            },
    ) {
        Image(
            painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
            contentDescription = null,
            colorFilter = ColorFilter.tint(lerp(Ink, Color(0xFFFFC2CF), lit)),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun GlassCircleButton(icon: Int, description: String, size: Dp = 50.dp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.55f, stiffness = 700f), label = "glassCirclePress")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .padding(2.dp)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.05f))))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(Ink),
            modifier = Modifier.size(21.dp),
        )
    }
}

// ---- timeline -----------------------------------------------------------------------------------

private const val Points = 48
private val CrestHeight = 38.dp
private val LineArea = 26.dp

/**
 * The timeline: a crest over a thin line, the line lit up to where the song is with the playhead on it, the times
 * under it. Tap or drag anywhere on it to seek. The crest is the music's live spectrum (low notes left, high notes
 * right) while it can be heard through Mochy's analyser; when it can't, it's the song's own shape from start to end
 * (its real loudness once Mochy has analysed it, otherwise a decorative shape that's the same every time for the same
 * song), lit up to the playhead. The two fade into each other, so nothing jumps.
 */
@Composable
private fun ReplayTimeline(
    position: LivePosition,
    pulse: ReplayPulse,
    palette: () -> ReplayPalette,
    clock: () -> Float,
    motion: Boolean,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val connection = LocalPlayerConnection.current
    val duration = rememberDurationMs()
    val shape = rememberWaveShape()
    val interactive = LocalStyleInteractive.current
    val drag = remember { mutableFloatStateOf(Float.NaN) }
    val seekLabel = stringResource(R.string.etc_seek)
    val seconds = rememberPlayedSeconds(position)

    // a new song's shape grows out of the last one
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
    val held = remember { floatArrayOf(0f) }
    val levels = remember { FloatArray(Points) }
    val envelope = remember { FloatArray(Bins) }
    val crest = remember { Path() }
    val fill = remember { Path() }

    fun seek(fraction: Float) {
        val c = connection ?: return
        c.seekTo((fraction.coerceIn(0f, 1f) * duration).toLong())
    }

    Column(modifier.fillMaxWidth()) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(CrestHeight + LineArea)
                .graphicsLayer()
                .semantics {
                    contentDescription = seekLabel
                    stateDescription = makeTimeString(seconds * 1000L)
                    setProgress { target ->
                        seek(target)
                        true
                    }
                }
                .pointerInput(interactive, duration) {
                    whileStyleInteractive(interactive) {
                        detectTapGestures(onTap = { seek(it.x / size.width) })
                    }
                }
                .pointerInput(interactive, duration) {
                    whileStyleInteractive(interactive) {
                        detectHorizontalDragGestures(
                            onDragStart = { drag.floatValue = (it.x / size.width).coerceIn(0f, 1f) },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                drag.floatValue = (change.position.x / size.width).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                val f = drag.floatValue
                                if (!f.isNaN()) seek(f)
                                drag.floatValue = Float.NaN
                            },
                            onDragCancel = { drag.floatValue = Float.NaN },
                        )
                    }
                }
                .drawWithCache {
                    val p = palette()
                    val colours = Brush.horizontalGradient(listOf(p.primary, p.accent, p.secondary))
                    val played = Brush.horizontalGradient(listOf(p.primary, p.accent))
                    onDrawBehind {
                        val w = size.width
                        val crestH = CrestHeight.toPx()
                        val lineY = crestH + LineArea.toPx() * 0.42f
                        val dragging = drag.floatValue
                        val fraction = if (!dragging.isNaN()) dragging else (position.positionMs().toFloat() / duration).coerceIn(0f, 1f)
                        val playedX = w * fraction
                        val live = pulse.liveness()
                        val bands = pulse.bands()
                        if (playing && motion) held[0] = clock()
                        val t = held[0]
                        mixInto(envelope, from.value, shown.value, morph.value)

                        for (i in 0 until Points) {
                            val x = i / (Points - 1f)
                            val env = envelope[(x * (Bins - 1)).roundToInt()] * (0.86f + 0.14f * sin(t * 2.2f + i * 0.45f))
                            // the bands spread across the width, the high ones lifted a little so they show
                            val at = x * (bands.size - 1)
                            val lo = at.toInt().coerceIn(0, bands.size - 1)
                            val hi = (lo + 1).coerceAtMost(bands.size - 1)
                            val spec = (bands[lo] + (bands[hi] - bands[lo]) * (at - lo)) * (0.85f + 0.5f * x)
                            levels[i] = (env * 0.72f * (1f - live) + spec.coerceIn(0f, 1f) * live).coerceIn(0f, 1f)
                        }
                        crest.reset()
                        var px = 0f
                        var py = 0f
                        for (i in 0 until Points) {
                            val x = w * i / (Points - 1)
                            val y = crestH - crestH * 0.92f * levels[i] - 1.dp.toPx()
                            if (i == 0) crest.moveTo(x, y) else {
                                crest.quadraticTo(px, py, (px + x) / 2f, (py + y) / 2f)
                                if (i == Points - 1) crest.lineTo(x, y)
                            }
                            px = x
                            py = y
                        }
                        fill.reset()
                        fill.addPath(crest)
                        fill.lineTo(w, crestH)
                        fill.lineTo(0f, crestH)
                        fill.close()

                        // lit up to the playhead for the song's shape, all lit for the live sound
                        val litTo = playedX + (w - playedX) * live
                        clipRect(right = litTo) {
                            drawPath(fill, colours, alpha = 0.2f)
                            drawPath(crest, colours, alpha = 0.3f, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            drawPath(crest, colours, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        clipRect(left = litTo) {
                            drawPath(fill, Color.White, alpha = 0.04f)
                            drawPath(crest, Color.White, alpha = 0.22f, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        // little lights on the crest's peaks, as in the design
                        var lights = 0
                        for (i in 2 until Points - 2) {
                            val v = levels[i]
                            if (v > 0.32f && v >= levels[i - 1] && v >= levels[i + 1] && v > levels[i - 2] && v > levels[i + 2]) {
                                val x = w * i / (Points - 1)
                                if (x > litTo) continue
                                val y = crestH - crestH * 0.92f * v - 1.dp.toPx()
                                val c = lerp(lerp(p.primary, p.accent, (i / (Points - 1f) * 2f).coerceAtMost(1f)), p.secondary, ((i / (Points - 1f) - 0.5f) * 2f).coerceIn(0f, 1f))
                                drawCircle(c.copy(alpha = 0.35f), radius = 5.dp.toPx(), center = Offset(x, y))
                                drawCircle(Color.White, radius = 1.8.dp.toPx(), center = Offset(x, y))
                                if (++lights >= 7) break
                            }
                        }

                        // the line, the played part, the playhead
                        val stroke = 3.5.dp.toPx()
                        drawLine(Color.White.copy(alpha = 0.16f), Offset(stroke / 2f, lineY), Offset(w - stroke / 2f, lineY), strokeWidth = stroke, cap = StrokeCap.Round)
                        if (playedX > 0f) {
                            drawLine(played, Offset(stroke / 2f, lineY), Offset(playedX.coerceAtLeast(stroke / 2f), lineY), strokeWidth = stroke, cap = StrokeCap.Round)
                        }
                        val thumb = Offset(playedX.coerceIn(stroke, w - stroke), lineY)
                        drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.5f), Color.Transparent), center = thumb, radius = 13.dp.toPx()), radius = 13.dp.toPx(), center = thumb)
                        drawCircle(Color.White, radius = (if (dragging.isNaN()) 6.5f else 8.5f).dp.toPx(), center = thumb)
                    }
                },
        )
        Row(Modifier.fillMaxWidth().offset(y = (-4).dp)) {
            val dragging = drag.floatValue
            Text(
                text = makeTimeString(if (!dragging.isNaN()) (dragging * duration).toLong() else seconds * 1000L),
                color = InkSoft,
                style = TextStyle(fontSize = 13.sp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (duration > 1L) makeTimeString(duration) else "",
                color = InkSoft,
                style = TextStyle(fontSize = 13.sp),
            )
        }
    }
}

// ---- utility row --------------------------------------------------------------------------------

// output, equalizer, speed and pitch, sleep timer: each opens Mochy's own sheet or page for it
@Composable
private fun ReplayUtilityRow(actions: StyleActions, palette: () -> ReplayPalette, modifier: Modifier = Modifier, queue: Boolean = false) {
    val connection = LocalPlayerConnection.current
    val sleeping = connection?.service?.sleepTimer?.isActive == true
    val centres = floatArrayOf(0.1f, 0.25f, 0.4f, 0.6f, 0.75f, 0.9f)
    Layout(
        modifier = modifier.fillMaxWidth().height(48.dp),
        content = {
            UtilityButton(R.drawable.cast, stringResource(R.string.etc_output), palette) { actions.onOpenSheet?.invoke(SheetKind.Output) }
            UtilityDivider()
            UtilityButton(R.drawable.graphic_eq, stringResource(R.string.etc_equalizer), palette) {
                val eq = actions.onEqualizer
                if (eq != null) eq() else actions.onOpenSheet?.invoke(SheetKind.PlayerMenu)
            }
            UtilityButton(R.drawable.sliders, stringResource(R.string.etc_audio_settings), palette) { actions.onOpenSheet?.invoke(SheetKind.Speed) }
            UtilityDivider()
            if (queue) {
                UtilityButton(R.drawable.queue_music, stringResource(R.string.etc_up_next_open), palette) { actions.onQueue?.invoke() }
            } else {
                UtilityButton(R.drawable.timer, stringResource(R.string.etc_sleep_timer), palette, active = sleeping) {
                    actions.onOpenSheet?.invoke(SheetKind.SleepTimer)
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val height = constraints.maxHeight.coerceAtLeast(placeables.maxOfOrNull { it.height } ?: 0)
        layout(width, height) {
            placeables.forEachIndexed { i, pl ->
                pl.place((width * centres[i] - pl.width / 2f).roundToInt(), (height - pl.height) / 2)
            }
        }
    }
}

@Composable
private fun UtilityButton(icon: Int, description: String, palette: () -> ReplayPalette, active: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, spring(dampingRatio = 0.55f, stiffness = 700f), label = "utilityPress")
    val shape = RoundedCornerShape(14.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(52.dp, 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp, 40.dp)
                .clip(shape)
                .drawBehind {
                    val p = palette()
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.11f), Color.White.copy(alpha = 0.04f))))
                    if (active) drawRect(p.primary.copy(alpha = 0.28f))
                }
                .border(1.dp, Color.White.copy(alpha = if (active) 0.3f else 0.11f), shape),
        ) {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Ink),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun UtilityDivider() {
    Spacer(Modifier.size(width = 1.dp, height = 30.dp).background(Color.White.copy(alpha = 0.16f)))
}

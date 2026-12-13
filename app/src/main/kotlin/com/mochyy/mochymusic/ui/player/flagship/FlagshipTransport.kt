package com.mochyy.mochymusic.ui.player.flagship

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.FlagshipTransportLayout
import com.mochyy.mochymusic.ui.component.tapOrHold
import com.mochyy.mochymusic.ui.player.HoldFastFactor
import com.mochyy.mochymusic.ui.player.HoldSlowFactor
import com.mochyy.mochymusic.ui.player.HoldSpeed
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.mochyy.mochymusic.ui.component.RemoteFocus

// the design's phone is this many of its units across; one unit of every shape is the screen's width over this
private const val DesignWidth = 1172f

// where each button's centre sits across the row, as in the design
private val ThreeCentres = floatArrayOf(0.215f, 0.5f, 0.785f)
private val TenCentres = floatArrayOf(0.1485f, 0.2981f, 0.5f, 0.7019f, 0.8507f)

// the ten second row's white circle and its outer icons, in design units
private const val TenCircle = 187f
private const val TenIconWidth = 100f
private const val TenIconHeight = 99f
private const val QueueIconSize = 96f
private const val RepeatIconWidth = 80f
private const val RepeatIconHeight = 65f

// how far a ten second skip goes
private const val TenSecondsMs = 10_000L

private val ButtonTouch = 76.dp
private val TenSkipTouch = 58.dp

// REPLAY's row: where each control's centre sits, and its sizes. Compact, but every target stays at least 48dp
private val ReplayCentres = floatArrayOf(0.1f, 0.295f, 0.5f, 0.705f, 0.9f)
private val ReplayPlayCircle = 64.dp
private val ReplayPlayTouch = 72.dp
private val ReplayPlayGlyph = 22.dp
private val ReplaySkipGlyph = 18.dp
private val ReplaySkipTouch = 52.dp
private val ReplayChipTouch = 48.dp
private val ReplayChip = 40.dp
// REPLAY's own player: a bigger play button with room round it for its glow, and wider chips
private val ReplayLargeCircle = 74.dp
private val ReplayLargeTouch = 92.dp
private val ReplayLargeGlyph = 25.dp
private val ReplayLargeChip = DpSize(48.dp, 38.dp)

/**
 * ETC Labs: how REPLAY's own player dresses the REPLAY row: the song's colours, and the clock and sound level its play
 * button's liquid glow follows. Everything is read while drawing, so the glow redraws the button alone.
 */
@androidx.compose.runtime.Stable
class ReplayTransportLook(
    val accent: () -> Color,
    val secondary: () -> Color,
    /** seconds, from the backdrop's own clock (it already ticks while the player shows, at 30 steps a second) */
    val time: () -> Float,
    /** 0 quiet to 1 loud, from the live spectrum's low end, 0 when there's none */
    val level: () -> Float,
)

// the play buttons and both skips, as the new flagship lays them out; reads the player itself
@Composable
fun FlagshipTransportRow(
    layout: FlagshipTransportLayout,
    modifier: Modifier = Modifier,
    queueOpen: Boolean = false,
    onQueue: () -> Unit = {},
    // tighter sizing for compact landscape columns so buttons never collide
    compact: Boolean = false,
    // ETC Labs: set by REPLAY's own player
    replayLook: ReplayTransportLook? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val transportState by playerConnection.uiState.transportState.collectAsState()
    val shapes = rememberTransportShapes(small = layout != FlagshipTransportLayout.THREE)

    val holdSpeed = remember(playerConnection) { HoldSpeed(playerConnection.player) }
    // a hold that outlives the row (the player closed under the finger) still lets go
    DisposableEffect(holdSpeed) { onDispose { holdSpeed.end() } }

    val onPlayPause: () -> Unit = {
        if (transportState.playbackState == Player.STATE_ENDED) {
            playerConnection.player.seekTo(0, 0)
            playerConnection.player.playWhenReady = true
        } else {
            playerConnection.togglePlayPause()
        }
    }
    val ended = transportState.playbackState == Player.STATE_ENDED

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // scale down cleanly on narrow landscape columns so adjacent buttons never overlap
        val unit = (maxWidth / DesignWidth).coerceIn(if (compact) 0.14.dp else 0.18.dp, 0.42.dp)
        val threeTouch = minOf(if (compact) 50.dp else ButtonTouch, maxWidth * 0.27f).coerceAtLeast(36.dp)
        val fiveSkipTouch = minOf(if (compact) 42.dp else TenSkipTouch, maxWidth * 0.145f).coerceAtLeast(32.dp)
        val fiveOuterTouch = minOf(if (compact) 40.dp else 56.dp, maxWidth * 0.145f).coerceAtLeast(32.dp)
        when (layout) {
            FlagshipTransportLayout.THREE -> {
                SlotRow(ThreeCentres) {
                    SkipButton(
                        shapes = shapes, unit = unit, backwards = true,
                        enabled = transportState.canSkipPrevious,
                        onClick = playerConnection::seekToPrevious,
                        onHoldStart = { holdSpeed.start(HoldSlowFactor) },
                        onHoldEnd = holdSpeed::end,
                        holdLabel = "0.5×", holdPulseMs = 900L,
                        description = stringResource(R.string.flagship_previous),
                        touch = threeTouch,
                    )
                    PlayButton(
                        shapes = shapes, unit = unit, playing = transportState.isPlaying, ended = ended,
                        circle = false, onClick = onPlayPause, touch = threeTouch,
                    )
                    SkipButton(
                        shapes = shapes, unit = unit, backwards = false,
                        enabled = transportState.canSkipNext,
                        onClick = playerConnection::seekToNext,
                        onHoldStart = { holdSpeed.start(HoldFastFactor) },
                        onHoldEnd = holdSpeed::end,
                        holdLabel = "2×", holdPulseMs = 420L,
                        description = stringResource(R.string.flagship_next),
                        touch = threeTouch,
                    )
                }
            }
            FlagshipTransportLayout.REPLAY -> {
                val accent = replayLook?.accent?.invoke()
                    ?: com.mochyy.mochymusic.ui.theme.ArtworkPalette.from(com.mochyy.mochymusic.LocalArtworkColor.current).accent
                // the glyphs keep the flagship's own shapes, sized for the smaller row
                val skipUnit = ReplaySkipGlyph / shapes.skipSize.height
                val playUnit = (if (replayLook != null) ReplayLargeGlyph else ReplayPlayGlyph) / shapes.playSize.height
                SlotRow(ReplayCentres) {
                    ReplayChipButton(
                        icon = R.drawable.shuffle,
                        active = transportState.shuffleModeEnabled,
                        accent = accent,
                        onClick = playerConnection::toggleShuffle,
                        description = stringResource(R.string.shuffle),
                        wide = replayLook != null,
                    )
                    SkipButton(
                        shapes = shapes, unit = skipUnit, backwards = true,
                        enabled = transportState.canSkipPrevious,
                        onClick = playerConnection::seekToPrevious,
                        onHoldStart = { holdSpeed.start(HoldSlowFactor) },
                        onHoldEnd = holdSpeed::end,
                        holdLabel = "0.5\u00D7", holdPulseMs = 900L,
                        description = stringResource(R.string.flagship_previous),
                        touch = ReplaySkipTouch,
                    )
                    ReplayPlayButton(
                        shapes = shapes, unit = playUnit, playing = transportState.isPlaying, ended = ended,
                        accent = accent, onClick = onPlayPause,
                        look = replayLook,
                    )
                    SkipButton(
                        shapes = shapes, unit = skipUnit, backwards = false,
                        enabled = transportState.canSkipNext,
                        onClick = playerConnection::seekToNext,
                        onHoldStart = { holdSpeed.start(HoldFastFactor) },
                        onHoldEnd = holdSpeed::end,
                        holdLabel = "2\u00D7", holdPulseMs = 420L,
                        description = stringResource(R.string.flagship_next),
                        touch = ReplaySkipTouch,
                    )
                    ReplayChipButton(
                        icon = if (transportState.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat,
                        active = transportState.repeatMode != Player.REPEAT_MODE_OFF,
                        accent = accent,
                        onClick = playerConnection::toggleRepeat,
                        description = stringResource(R.string.flagship_repeat),
                        wide = replayLook != null,
                    )
                }
            }
            FlagshipTransportLayout.TEN_SECONDS, FlagshipTransportLayout.QUEUE_REPEAT -> {
                val skipUnit = unit
                val circle = (unit * TenCircle).coerceAtMost(maxWidth * 0.19f)
                val playPad = minOf(if (compact) 6.dp else 14.dp, maxWidth * 0.025f)
                SlotRow(TenCentres) {
                    if (layout == FlagshipTransportLayout.TEN_SECONDS) {
                        TenSecondsButton(
                            forward = false,
                            iconSize = DpSize(unit * TenIconWidth, unit * TenIconHeight),
                            onClick = {
                                playerConnection.seekTo((playerConnection.effectivePositionMs - TenSecondsMs).coerceAtLeast(0L))
                            },
                            description = stringResource(R.string.flagship_back_ten),
                            touch = fiveOuterTouch,
                        )
                    } else {
                        QueueButton(
                            active = queueOpen,
                            iconSize = DpSize(unit * QueueIconSize, unit * QueueIconSize),
                            onClick = onQueue,
                            description = stringResource(R.string.flagship_queue),
                            touch = fiveOuterTouch,
                        )
                    }
                    SkipButton(
                        shapes = shapes, unit = skipUnit, backwards = true,
                        enabled = transportState.canSkipPrevious,
                        onClick = playerConnection::seekToPrevious,
                        onHoldStart = { holdSpeed.start(HoldSlowFactor) },
                        onHoldEnd = holdSpeed::end,
                        holdLabel = "0.5×", holdPulseMs = 900L,
                        description = stringResource(R.string.flagship_previous),
                        touch = fiveSkipTouch,
                    )
                    PlayButton(
                        shapes = shapes, unit = unit,
                        playing = transportState.isPlaying, ended = ended,
                        circle = true, circleSize = circle, onClick = onPlayPause, touch = circle + playPad,
                    )
                    SkipButton(
                        shapes = shapes, unit = skipUnit, backwards = false,
                        enabled = transportState.canSkipNext,
                        onClick = playerConnection::seekToNext,
                        onHoldStart = { holdSpeed.start(HoldFastFactor) },
                        onHoldEnd = holdSpeed::end,
                        holdLabel = "2×", holdPulseMs = 420L,
                        description = stringResource(R.string.flagship_next),
                        touch = fiveSkipTouch,
                    )
                    if (layout == FlagshipTransportLayout.TEN_SECONDS) {
                        TenSecondsButton(
                            forward = true,
                            iconSize = DpSize(unit * TenIconWidth, unit * TenIconHeight),
                            onClick = {
                                val duration = playerConnection.effectiveDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                playerConnection.seekTo((playerConnection.effectivePositionMs + TenSecondsMs).coerceAtMost(duration))
                            },
                            description = stringResource(R.string.flagship_forward_ten),
                            touch = fiveOuterTouch,
                        )
                    } else {
                        RepeatButton(
                            repeatMode = transportState.repeatMode,
                            iconSize = DpSize(unit * RepeatIconWidth, unit * RepeatIconHeight),
                            onClick = playerConnection::toggleRepeat,
                            description = stringResource(R.string.flagship_repeat),
                            touch = fiveOuterTouch,
                        )
                    }
                }
            }
        }
    }
}

// REPLAY: play in a glass circle; its ring takes the artwork's colour, turns once and brightens when the music
// starts or stops, and is otherwise still, so it draws nothing extra while a song plays or the player is closed
@Composable
private fun ReplayPlayButton(
    shapes: TransportShapes,
    unit: Dp,
    playing: Boolean,
    ended: Boolean,
    accent: Color,
    onClick: () -> Unit,
    look: ReplayTransportLook? = null,
) {
    val source = remember { MutableInteractionSource() }
    val press = pressScale(source)
    val glyph = rememberPlayGlyph(playing)
    val circleSize = if (look != null) ReplayLargeCircle else ReplayPlayCircle
    val glyphSize = if (look != null) ReplayLargeGlyph else ReplayPlayGlyph
    val auraPath = remember { androidx.compose.ui.graphics.Path() }
    val description = stringResource(if (playing) R.string.flagship_pause else R.string.flagship_play)
    val spin = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(playing) {
        if (first) {
            first = false
            return@LaunchedEffect
        }
        spin.snapTo(0f)
        spin.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing))
    }
    val glow by animateFloatAsState(
        targetValue = if (playing) 1f else 0.5f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "replayRingGlow",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(if (look != null) ReplayLargeTouch else ReplayPlayTouch)
            .graphicsLayer {
                val s = press()
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = source, indication = RemoteFocus, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .drawBehind {
                if (look != null) drawReplayAura(auraPath, look, circleSize.toPx() / 2f, glow)
                val ringWidth = 2.dp.toPx()
                rotate(spin.value * 360f) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            listOf(
                                accent.copy(alpha = 0f),
                                accent.copy(alpha = 0.85f * glow),
                                Color.White.copy(alpha = 0.75f * glow),
                                accent.copy(alpha = 0.35f * glow),
                                accent.copy(alpha = 0f),
                            ),
                        ),
                        radius = if (look != null) circleSize.toPx() / 2f + ringWidth else size.minDimension / 2f - ringWidth,
                        style = Stroke(width = ringWidth),
                    )
                }
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(circleSize)
                .graphicsLayer {
                    val s = glyph.squash.value
                    scaleX = 0.9f + 0.1f * s
                    scaleY = 0.9f + 0.1f * s
                }
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.2f), Color.White.copy(alpha = 0.07f))))
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
        ) {
            if (ended) {
                Image(
                    painter = painterResource(R.drawable.replay),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier.size(glyphSize),
                )
            } else {
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind { drawPlayGlyph(shapes, glyph, unit.toPx(), Color.White) },
                )
            }
        }
    }
}

// REPLAY: shuffle and repeat as small glass chips, lit with the artwork's colour while on
@Composable
private fun ReplayChipButton(
    icon: Int,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    description: String,
    wide: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val press = pressScale(source)
    val lit by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "replayChipLit",
    )
    val chipShape = RoundedCornerShape(if (wide) 14.dp else 13.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ReplayChipTouch)
            .graphicsLayer {
                val s = press()
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = source, indication = RemoteFocus, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Switch
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .then(if (wide) Modifier.size(ReplayLargeChip) else Modifier.size(ReplayChip))
                .clip(chipShape)
                .background(androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.07f), accent.copy(alpha = 0.3f), lit))
                .border(1.dp, Color.White.copy(alpha = 0.1f + 0.2f * lit), chipShape),
        ) {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.72f + 0.28f * lit)),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// REPLAY's own player: a soft liquid light round the play button, its edge a few slow waves that swell with the low end
// of the music, in the song's two colours; drawn with the button from the backdrop's clock, so nothing else redraws
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawReplayAura(
    path: androidx.compose.ui.graphics.Path,
    look: ReplayTransportLook,
    radius: Float,
    glow: Float,
) {
    val t = look.time()
    val level = look.level().coerceIn(0f, 1f)
    val accent = look.accent()
    val secondary = look.secondary()
    val c = center
    path.reset()
    val points = 72
    for (i in 0..points) {
        val a = (i % points) / points.toFloat() * 2f * Math.PI.toFloat()
        val wobble = 0.07f * kotlin.math.sin(3f * a + t * 0.9f) +
            0.05f * kotlin.math.sin(5f * a - t * 1.3f + 1.1f) +
            0.04f * kotlin.math.sin(2f * a + t * 0.6f + 2.3f)
        // leaning a little to the right and down, the way the light falls in the design
        val lean = 0.10f * (0.5f + 0.5f * kotlin.math.cos(a - 0.6f))
        val r = radius * (1.16f + wobble * (0.6f + 0.4f * glow) + lean + 0.14f * level)
        val x = c.x + r * kotlin.math.cos(a)
        val y = c.y + r * kotlin.math.sin(a)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(
        path,
        Brush.radialGradient(
            0f to accent.copy(alpha = 0.34f * glow),
            0.62f to secondary.copy(alpha = 0.22f * glow),
            1f to secondary.copy(alpha = 0f),
            center = c,
            radius = radius * 1.55f,
        ),
    )
    drawPath(
        path,
        Brush.sweepGradient(
            listOf(
                accent.copy(alpha = 0.55f * glow),
                Color.White.copy(alpha = 0.35f * glow),
                secondary.copy(alpha = 0.6f * glow),
                accent.copy(alpha = 0.1f * glow),
                accent.copy(alpha = 0.55f * glow),
            ),
            center = c,
        ),
        style = Stroke(width = 1.2.dp.toPx()),
    )
}

// each child centred on its share of the width, all on one centre line
@Composable
private fun SlotRow(centres: FloatArray, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val width = constraints.maxWidth
        layout(width, height) {
            placeables.forEachIndexed { i, p ->
                val x = (width * centres.getOrElse(i) { 0.5f } - p.width / 2f).roundToInt()
                p.place(x, (height - p.height) / 2)
            }
        }
    }
}

// shrinks a little under the finger and springs back, read while drawing only
@Composable
private fun pressScale(source: MutableInteractionSource): () -> Float {
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 720f),
        label = "flagshipPress",
    )
    return { scale.value }
}

@Composable
private fun PlayButton(
    shapes: TransportShapes,
    unit: Dp,
    playing: Boolean,
    ended: Boolean,
    circle: Boolean,
    onClick: () -> Unit,
    circleSize: Dp = 0.dp,
    touch: Dp = ButtonTouch,
) {
    val source = remember { MutableInteractionSource() }
    val press = pressScale(source)
    val glyph = rememberPlayGlyph(playing)
    val description = stringResource(if (playing) R.string.flagship_pause else R.string.flagship_play)
    val glyphColor = if (circle) Color.Black else Color.White
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(if (circle) touch else touch)
            .graphicsLayer {
                val s = press()
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = source, indication = RemoteFocus, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(if (circle) circleSize else touch)
                .then(
                    if (circle) {
                        // the white circle squashes and bounces along with its glyph
                        Modifier
                            .graphicsLayer {
                                val s = glyph.squash.value
                                scaleX = 0.85f + 0.15f * s
                                scaleY = 0.85f + 0.15f * s
                            }
                            .clip(CircleShape)
                            .background(Color.White)
                    } else Modifier
                ),
        ) {
            if (ended) {
                Image(
                    painter = painterResource(R.drawable.replay),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(glyphColor),
                    modifier = Modifier.size(shapes.playSize.height.let { unit * it * 0.9f }),
                )
            } else {
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind { drawPlayGlyph(shapes, glyph, unit.toPx(), glyphColor) },
                )
            }
        }
    }
}

@Composable
private fun SkipButton(
    shapes: TransportShapes,
    unit: Dp,
    backwards: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
    holdLabel: String,
    holdPulseMs: Long,
    description: String,
    // narrower in the ten second row, where a wide one would reach into the ring beside it
    touch: Dp = ButtonTouch,
) {
    val scope = rememberCoroutineScope()
    val cycle = remember { SkipCycleState() }
    val source = remember { MutableInteractionSource() }
    val press = pressScale(source)
    var holding by remember { mutableStateOf(false) }
    // the triangles keep running while it's held, so the button itself shows it's going faster or slower
    LaunchedEffect(holding) {
        while (holding) {
            launch { cycle.step() }
            kotlinx.coroutines.delay(holdPulseMs)
        }
    }
    val badgeState = animateFloatAsState(
        targetValue = if (holding) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 520f),
        label = "flagshipHoldBadge",
    )
    val showBadge by remember { androidx.compose.runtime.derivedStateOf { badgeState.value > 0.01f } }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(touch)
            .graphicsLayer {
                val s = press()
                scaleX = s
                scaleY = s
                alpha = if (enabled) 1f else 0.36f
            }
            .tapOrHold(
                enabled = enabled,
                onTap = {
                    scope.launch { cycle.step() }
                    onClick()
                },
                onHoldStart = {
                    holding = true
                    onHoldStart()
                },
                onHoldEnd = {
                    holding = false
                    onHoldEnd()
                },
                interactionSource = source,
            )
            .semantics {
                contentDescription = description
                role = Role.Button
            },
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawSkipGlyph(shapes, cycle.phase(), unit.toPx(), Color.White, backwards) },
        )
        if (showBadge) {
            Text(
                text = holdLabel,
                color = Color.Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        val b = badgeState.value
                        alpha = b.coerceIn(0f, 1f)
                        val s = 0.6f + 0.4f * b
                        scaleX = s
                        scaleY = s
                        translationY = -(4.dp.toPx() + 12.dp.toPx() * b)
                    }
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.92f))
                    .padding(horizontal = 9.dp, vertical = 2.dp),
            )
        }
    }
}

// the design's round arrow with 10 in it; a tap gives it a quick turn its way and lets it bounce back
@Composable
private fun TenSecondsButton(
    forward: Boolean,
    iconSize: DpSize,
    onClick: () -> Unit,
    description: String,
    touch: Dp = 56.dp,
) {
    val scope = rememberCoroutineScope()
    val spin = remember { Animatable(0f) }
    val source = remember { MutableInteractionSource() }
    val press = pressScale(source)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(touch)
            .graphicsLayer {
                val s = press()
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = source, indication = RemoteFocus) {
                onClick()
                scope.launch {
                    spin.animateTo(1f, tween(durationMillis = 120, easing = FastOutSlowInEasing))
                    spin.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 260f))
                }
            }
            .semantics {
                contentDescription = description
                role = Role.Button
            },
    ) {
        TenSecondsIcon(iconSize, spin = { spin.value * (if (forward) 32f else -32f) })
    }
}

// the design uses one picture for both ways, so it isn't mirrored (that would flip the 10 too)
@Composable
private fun TenSecondsIcon(size: DpSize, spin: () -> Float = { 0f }) {
    Image(
        painter = painterResource(R.drawable.flagship_ten_seconds),
        contentDescription = null,
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = spin() },
    )
}

@Composable
private fun QueueButton(
    active: Boolean,
    iconSize: DpSize,
    onClick: () -> Unit,
    description: String,
    touch: Dp = 56.dp,
) {
    val source = remember { MutableInteractionSource() }
    val press = pressScale(source)
    val lit by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "flagshipQueueLit",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(touch)
            .graphicsLayer {
                val s = press()
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = source, indication = RemoteFocus, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
    ) {
        QueueIcon(iconSize)
        ActiveDot(lit = { lit }, offsetY = iconSize.height / 2 + 5.dp)
    }
}

@Composable
private fun RepeatButton(
    repeatMode: Int,
    iconSize: DpSize,
    onClick: () -> Unit,
    description: String,
    touch: Dp = 56.dp,
) {
    val scope = rememberCoroutineScope()
    val spin = remember { Animatable(0f) }
    val source = remember { MutableInteractionSource() }
    val press = pressScale(source)
    val active = repeatMode != Player.REPEAT_MODE_OFF
    val lit by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "flagshipRepeatLit",
    )
    val oneState = animateFloatAsState(
        targetValue = if (repeatMode == Player.REPEAT_MODE_ONE) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 520f),
        label = "flagshipRepeatOne",
    )
    val showOne by remember { androidx.compose.runtime.derivedStateOf { oneState.value > 0.01f } }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(touch)
            .graphicsLayer {
                val s = press()
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = source, indication = RemoteFocus) {
                onClick()
                scope.launch {
                    spin.animateTo(1f, tween(durationMillis = 120, easing = FastOutSlowInEasing))
                    spin.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 260f))
                }
            }
            .semantics {
                contentDescription = description
                role = Role.Button
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            RepeatIcon(iconSize, spin = { spin.value * 28f })
            if (showOne) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp)
                        .size(13.dp)
                        .graphicsLayer {
                            val s = oneState.value.coerceIn(0f, 1.2f)
                            alpha = s.coerceIn(0f, 1f)
                            scaleX = s
                            scaleY = s
                        }
                        .clip(CircleShape)
                        .background(Color.White),
                ) {
                    Text(
                        text = "1",
                        color = Color.Black,
                        fontSize = 8.sp,
                        lineHeight = 8.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        ActiveDot(lit = { lit }, offsetY = iconSize.height / 2 + 6.dp)
    }
}

@Composable
private fun ActiveDot(lit: () -> Float, offsetY: Dp) {
    Box(
        modifier = Modifier
            .offset(y = offsetY)
            .size(4.dp)
            .graphicsLayer {
                val a = lit()
                alpha = a
                scaleX = a
                scaleY = a
            }
            .background(Color.White, CircleShape),
    )
}

@Composable
private fun QueueIcon(size: DpSize) {
    Image(
        painter = painterResource(R.drawable.flagship_queue),
        contentDescription = null,
        modifier = Modifier.size(size),
    )
}

@Composable
private fun RepeatIcon(size: DpSize, spin: () -> Float = { 0f }) {
    Image(
        painter = painterResource(R.drawable.repeat),
        contentDescription = null,
        colorFilter = ColorFilter.tint(Color.White),
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = spin() },
    )
}

// a layout drawn small and still, for the editor's controls sheet
@Composable
fun TransportLayoutPreview(layout: FlagshipTransportLayout, modifier: Modifier = Modifier) {
    val five = layout != FlagshipTransportLayout.THREE
    val shapes = rememberTransportShapes(small = five)
    val still = remember { PlayGlyphState(playing = false) }
    val unit = 0.2.dp
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (five) 12.dp else 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        when (layout) {
            FlagshipTransportLayout.TEN_SECONDS -> TenSecondsIcon(DpSize(unit * TenIconWidth, unit * TenIconHeight))
            FlagshipTransportLayout.QUEUE_REPEAT -> QueueIcon(DpSize(unit * QueueIconSize, unit * QueueIconSize))
            FlagshipTransportLayout.REPLAY -> SmallIcon(R.drawable.shuffle)
            FlagshipTransportLayout.THREE -> {}
        }
        StillSkip(shapes, unit, backwards = true)
        if (five) {
            Box(
                modifier = Modifier
                    .size(unit * TenCircle)
                    .clip(CircleShape)
                    .background(Color.White)
                    .drawBehind { drawPlayGlyph(shapes, still, unit.toPx(), Color.Black) },
            )
        } else {
            Spacer(
                modifier = Modifier
                    .size(unit * shapes.playSize.height)
                    .drawBehind { drawPlayGlyph(shapes, still, unit.toPx(), Color.White) },
            )
        }
        StillSkip(shapes, unit, backwards = false)
        when (layout) {
            FlagshipTransportLayout.TEN_SECONDS -> TenSecondsIcon(DpSize(unit * TenIconWidth, unit * TenIconHeight))
            FlagshipTransportLayout.QUEUE_REPEAT -> RepeatIcon(DpSize(unit * RepeatIconWidth, unit * RepeatIconHeight))
            FlagshipTransportLayout.REPLAY -> SmallIcon(R.drawable.repeat)
            FlagshipTransportLayout.THREE -> {}
        }
    }
}

// the row at the live player's own size and spacing, still and playing, for setup's tutorial where there's no song to read
@Composable
internal fun TransportStill(layout: FlagshipTransportLayout, modifier: Modifier = Modifier) {
    val five = layout != FlagshipTransportLayout.THREE
    val shapes = rememberTransportShapes(small = five)
    val playing = remember { PlayGlyphState(playing = true) }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val unit = (maxWidth / DesignWidth).coerceIn(0.18.dp, 0.42.dp)
        if (!five) {
            SlotRow(ThreeCentres) {
                StillSkip(shapes, unit, backwards = true)
                Spacer(
                    modifier = Modifier
                        .size(ButtonTouch)
                        .drawBehind { drawPlayGlyph(shapes, playing, unit.toPx(), Color.White) },
                )
                StillSkip(shapes, unit, backwards = false)
            }
            return@BoxWithConstraints
        }
        val circle = (unit * TenCircle).coerceAtMost(maxWidth * 0.19f)
        SlotRow(TenCentres) {
            when (layout) {
                FlagshipTransportLayout.TEN_SECONDS -> TenSecondsIcon(DpSize(unit * TenIconWidth, unit * TenIconHeight))
                FlagshipTransportLayout.REPLAY -> SmallIcon(R.drawable.shuffle)
                else -> QueueIcon(DpSize(unit * QueueIconSize, unit * QueueIconSize))
            }
            StillSkip(shapes, unit, backwards = true)
            Box(
                modifier = Modifier
                    .size(circle)
                    .clip(CircleShape)
                    .background(Color.White)
                    .drawBehind { drawPlayGlyph(shapes, playing, unit.toPx(), Color.Black) },
            )
            StillSkip(shapes, unit, backwards = false)
            if (layout == FlagshipTransportLayout.TEN_SECONDS) {
                TenSecondsIcon(DpSize(unit * TenIconWidth, unit * TenIconHeight))
            } else {
                RepeatIcon(DpSize(unit * RepeatIconWidth, unit * RepeatIconHeight))
            }
        }
    }
}

@Composable
private fun SmallIcon(icon: Int) {
    Image(
        painter = painterResource(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.8f)),
        modifier = Modifier.size(18.dp),
    )
}

@Composable
private fun StillSkip(shapes: TransportShapes, unit: Dp, backwards: Boolean) {
    Spacer(
        modifier = Modifier
            .size(width = unit * shapes.pairWidth + 2.dp, height = unit * shapes.skipSize.height + 2.dp)
            .drawBehind { drawSkipGlyph(shapes, 1f, unit.toPx(), Color.White, backwards) },
    )
}

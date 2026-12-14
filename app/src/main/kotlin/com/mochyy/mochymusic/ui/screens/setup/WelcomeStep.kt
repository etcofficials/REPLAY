// the first onboarding page, REPLAY's welcome (ETC Labs replaced Mochy's illustrated welcome with REPLAY's own design):
// the REPLAY wordmark, a glass play mark inside a ring of light, the tagline, what REPLAY offers, and the way in: create
// an account, sign in to the one you have, or use REPLAY without one

package com.mochyy.mochymusic.ui.screens.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.ui.utils.AppMotion
import kotlin.math.min

/** REPLAY's onboarding green, from ETC Labs' first-launch designs */
internal val ReplayGreen = Color(0xFF5EE3A1)
internal val ReplayGreenDeep = Color(0xFF1FBF7A)
private val Page = Color(0xFF050807)

/** how someone comes into REPLAY from the welcome page */
enum class WelcomeChoice { CreateAccount, SignIn, Local }

/**
 * [accountsAvailable] is false in a build without REPLAY Cloud: then there's nothing to create or sign in to, and the one
 * button starts REPLAY on this phone only.
 */
@Composable
fun WelcomeStep(isHiding: Boolean, accountsAvailable: Boolean, onChoice: (WelcomeChoice) -> Unit) {
    // one entrance and then stillness: nothing on this page animates once it has settled
    val enter = remember { Animatable(if (AppMotion.enabled) 0f else 1f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(1_100, easing = FastOutSlowInEasing)) }
    val leave by animateFloatAsState(if (isHiding) 1f else 0f, tween(380, easing = FastOutSlowInEasing), label = "welcomeLeave")
    fun part(from: Float, to: Float): Float = ((enter.value - from) / (to - from)).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Page)
            .drawBehind {
                // a soft green light behind the mark, nothing more
                drawRect(
                    Brush.radialGradient(
                        listOf(ReplayGreen.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.38f),
                        radius = size.minDimension * 0.75f,
                    ),
                )
            },
    ) {
        val u = min(maxWidth.value / 393f, maxHeight.value / 820f).coerceIn(0.78f, 1.6f)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp)
                .graphicsLayer { alpha = 1f - leave },
        ) {
            Spacer(Modifier.height((54f * u).dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    val t = part(0f, 0.45f)
                    alpha = t
                    translationY = (1f - t) * 12.dp.toPx()
                },
            ) {
                ReplayWordmark(Modifier.height((26f * u).dp), lit = ReplayGreen)
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.etc_by_etc_labs),
                    color = Color(0xFFB8C2BD),
                    fontSize = (13f * u).sp,
                    letterSpacing = (5f * u).sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.weight(0.7f))
            PlayMark(draw = { part(0.1f, 0.85f) }, modifier = Modifier.size((210f * u).dp))
            Spacer(Modifier.weight(0.6f))
            Text(
                text = buildAnnotatedString {
                    append(stringResource(R.string.etc_welcome_line1))
                    append("\n")
                    append(stringResource(R.string.etc_welcome_line2a))
                    withStyle(SpanStyle(color = ReplayGreen, fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold)) {
                        append(stringResource(R.string.etc_welcome_line2b))
                    }
                },
                color = Color.White,
                fontSize = (40f * u).sp,
                lineHeight = (46f * u).sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val t = part(0.35f, 0.75f)
                    alpha = t
                    translationY = (1f - t) * 16.dp.toPx()
                },
            )
            Spacer(Modifier.weight(0.5f))
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .graphicsLayer {
                        val t = part(0.55f, 0.9f)
                        alpha = t
                        translationY = (1f - t) * 14.dp.toPx()
                    },
            ) {
                Feature(R.drawable.graphic_eq, stringResource(R.string.etc_welcome_feature_mixes), Modifier.weight(1f))
                FeatureDivider()
                Feature(R.drawable.all_inclusive, stringResource(R.string.etc_welcome_feature_smart), Modifier.weight(1f))
                FeatureDivider()
                Feature(R.drawable.cloud, stringResource(R.string.etc_welcome_feature_sync), Modifier.weight(1f))
            }
            Spacer(Modifier.height((28f * u).dp))
            StepDots(current = 0, count = 4)
            Spacer(Modifier.height((24f * u).dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = part(0.6f, 1f) },
            ) {
                if (accountsAvailable) {
                    GreenButton(text = stringResource(R.string.etc_welcome_create), onClick = { onChoice(WelcomeChoice.CreateAccount) })
                    Spacer(Modifier.height(12.dp))
                    OutlineButton(text = stringResource(R.string.etc_welcome_sign_in), onClick = { onChoice(WelcomeChoice.SignIn) })
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.etc_welcome_local),
                        color = Color(0xFFB8C2BD),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onChoice(WelcomeChoice.Local) }
                            .semantics { role = Role.Button }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                } else {
                    GreenButton(text = stringResource(R.string.etc_welcome_start), onClick = { onChoice(WelcomeChoice.Local) })
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// the glass play triangle inside a ring of light that draws itself in once
@Composable
private fun PlayMark(draw: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawBehind {
            val t = draw()
            val c = center
            val ring = size.minDimension / 2f - 4.dp.toPx()
            // the ring sweeps round from the top left
            drawArc(
                Brush.sweepGradient(listOf(ReplayGreen.copy(alpha = 0f), ReplayGreen, ReplayGreen.copy(alpha = 0.2f), ReplayGreen.copy(alpha = 0f)), center = c),
                startAngle = 200f,
                sweepAngle = 250f * t,
                useCenter = false,
                topLeft = Offset(c.x - ring, c.y - ring),
                size = Size(ring * 2, ring * 2),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                alpha = t,
            )
            // the triangle: a soft glow, a dark glass body and a lit edge
            val s = size.minDimension * 0.46f * (0.88f + 0.12f * t)
            val left = c.x - s * 0.38f
            val path = Path().apply {
                moveTo(left, c.y - s * 0.5f)
                lineTo(left + s * 0.9f, c.y)
                lineTo(left, c.y + s * 0.5f)
                close()
            }
            drawCircle(Brush.radialGradient(listOf(ReplayGreen.copy(alpha = 0.22f * t), Color.Transparent), center = c, radius = s), radius = s, center = c)
            drawPath(path, Brush.linearGradient(listOf(Color(0xFF2A3B33), Color(0xFF0E1512)), start = Offset(left, c.y - s / 2), end = Offset(left + s, c.y + s / 2)), alpha = t)
            drawPath(path, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), ReplayGreen), start = Offset(left, c.y - s / 2), end = Offset(left + s, c.y + s / 2)), alpha = t, style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round))
        },
    )
}

@Composable
private fun Feature(icon: Int, label: String, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Image(painterResource(icon), contentDescription = null, colorFilter = ColorFilter.tint(Color.White), modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(label, color = Color(0xFFD9DED9), fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FeatureDivider() {
    Spacer(Modifier.padding(top = 6.dp).size(width = 1.dp, height = 52.dp).background(Color.White.copy(alpha = 0.12f)))
}

/** the onboarding's progress dots: welcome, terms, profile, REPLAY ID */
@Composable
internal fun StepDots(current: Int, count: Int, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        repeat(count) { i ->
            val on = i == current
            val width by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.8f), label = "dot")
            Spacer(
                Modifier
                    .size(width = (9f + 9f * width).dp, height = 9.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) ReplayGreen else Color.White.copy(alpha = 0.22f)),
            )
        }
    }
}

/** the onboarding's second button: the green edge without the fill, for the choice beside the main one */
@Composable
internal fun OutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "outlinePress")
    val shape = RoundedCornerShape(50)
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(ReplayGreen.copy(alpha = 0.06f))
            .border(1.5.dp, ReplayGreen.copy(alpha = 0.7f), shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .semantics { role = Role.Button },
    ) {
        Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** the onboarding's main green button, with an arrow, pressing in a little under the finger */
@Composable
internal fun GreenButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "greenPress")
    val shape = RoundedCornerShape(50)
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .height(60.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Color(0xFF8DEDBD), ReplayGreenDeep)))
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .semantics { role = Role.Button },
    ) {
        Text(text, color = Color(0xFF06140D), fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))
        Image(painterResource(R.drawable.arrow_forward), contentDescription = null, colorFilter = ColorFilter.tint(Color(0xFF06140D)), modifier = Modifier.size(22.dp))
    }
}

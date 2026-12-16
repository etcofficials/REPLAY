// Welcome.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.theme.LocalTokens

/** whether the welcome screen should stand in front of the app: nobody signed in, and they haven't chosen to go on without an account */
fun welcomeNeeded(signedIn: Boolean): Boolean = !signedIn && !Settings.getBool("guest", false)

/**
 * The first thing REPLAY for Windows shows when nobody is signed in: the REPLAY wordmark in its own colours, what an ETC
 * Account brings (the same account as REPLAY on Android, so likes, playlists, history and Blends follow you), and the
 * sign-in, create-account and forgotten-password forms. It rises in once; nothing on it moves afterwards, so it costs
 * nothing while it waits. "Continue without an account" goes straight to the app and can be undone in Settings.
 */
@Composable
fun WelcomeScreen(state: AppState) {
    val t = LocalTokens.current
    val opening = remember { Animatable(0f) }
    LaunchedEffect(Unit) { opening.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    fun Modifier.rise(index: Int) = graphicsLayer {
        val p = ((opening.value - index * 0.1f) / 0.5f).coerceIn(0f, 1f)
        alpha = p
        translationY = (1f - p) * 24f
    }
    Row(
        Modifier.fillMaxSize().background(t.background).drawBehind {
            drawRect(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.22f), Color.Transparent), center = Offset(size.width * 0.18f, size.height * 0.2f), radius = size.width * 0.6f))
            drawRect(Brush.radialGradient(listOf(t.accentAlt.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.85f, size.height * 0.9f), radius = size.width * 0.55f))
        },
    ) {
        // left: the brand and what the account is for
        Column(Modifier.weight(1f).fillMaxHeight().padding(64.dp), verticalArrangement = Arrangement.Center) {
            Box(Modifier.rise(0)) { Wordmark(44.dp) }
            Text("BY ETC LABS", color = t.inkSoft, fontSize = 13.sp, letterSpacing = 5.sp, modifier = Modifier.padding(top = 8.dp).rise(0))
            Text("Your music. Your moment.", color = t.ink, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 36.dp).rise(1))
            Spacer(Modifier.height(18.dp))
            listOf(
                "One ETC Account on your phone and this PC",
                "Your likes, playlists and listening history, synced",
                "Blend with friends, Discord status, synced lyrics",
            ).forEachIndexed { i, line ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 5.dp).rise(2 + i)) {
                    Box(Modifier.width(8.dp).height(8.dp).background(t.accent, androidx.compose.foundation.shape.CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Text(line, color = t.inkSoft, fontSize = 15.sp)
                }
            }
        }
        // right: the forms
        Column(
            Modifier.width(520.dp).fillMaxHeight().background(t.card.copy(alpha = 0.6f)).verticalScroll(rememberScrollState()).padding(48.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Welcome to REPLAY", color = t.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.rise(1))
            Text("Sign in with your ETC Account, or create one. It's the same account as REPLAY on Android.", color = t.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 22.dp).rise(1))
            Box(Modifier.rise(2)) { AccountForms(state) { codes -> state.pendingCodes = codes } }
            Text(
                "Continue without an account",
                color = t.accent, fontSize = 14.sp,
                modifier = Modifier.padding(top = 22.dp).rise(3).pointerHoverIcon(PointerIcon.Hand).clickable { Settings.put("guest", true); state.guestChosen = true },
            )
            Text("Without an account, your library stays on this PC only. You can sign in later in Settings.", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).rise(3))
        }
    }
}

// JapanVista.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Search's permanent colours: a soft pink-lavender Japanese evening, whatever is playing */
object JapanPalette {
    val page = Color(0xFF140E1C)
    val accent = Color(0xFFF2A7C3)
    val lavender = Color(0xFF6E5A9E)
    val blossom = Color(0xFFF7C6D9)
}

/**
 * Search's scene, the same every time: a real photograph of Mount Fuji, the Chureito Pagoda and cherry trees
 * ([photo] draws it; the platform loads it from the app's own files), graded toward a pink-lavender evening, with
 * blossom petals drifting down. The playing song only nudges the light: [songTint] (its colour) washes very lightly
 * over the sky, so a blue song cools it a little and a warm song warms it, and the scene itself never changes.
 */
@Composable
fun JapanVista(songTint: Color?, animate: Boolean, modifier: Modifier = Modifier, petalFps: Int = 24, photo: @Composable BoxScope.() -> Unit) {
    val tint by animateColorAsState(songTint ?: JapanPalette.accent, tween(1_400), label = "vistaTint")
    Box(modifier.clipToBounds().background(JapanPalette.page)) {
        photo()
        Box(
            Modifier.fillMaxSize().drawBehind {
                val w = size.width; val h = size.height
                // the evening grade: lavender high in the sky, blossom pink near the horizon, the photo still showing
                drawRect(Brush.verticalGradient(
                    0f to JapanPalette.lavender.copy(alpha = 0.55f), 0.35f to lerp(JapanPalette.lavender, JapanPalette.blossom, 0.5f).copy(alpha = 0.32f),
                    0.6f to JapanPalette.blossom.copy(alpha = 0.16f), 1f to Color.Transparent, startY = 0f, endY = h,
                ))
                // the playing song's light, barely: a soft glow of its colour over the sky
                val glow = Offset(w * 0.7f, h * 0.25f)
                drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.22f), Color.Transparent), glow, w * 0.8f), w * 0.8f, glow)
                // readable under the status bar and the heading, then into the page
                drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent), 0f, h * 0.2f))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, JapanPalette.page.copy(alpha = 0.55f), JapanPalette.page), h * 0.5f, h))
            },
        )
        Petals(listOf(JapanPalette.blossom, lerp(JapanPalette.blossom, Color.White, 0.35f), Color(0xFFEFA3C2)), animate, Modifier.fillMaxSize(), count = 9, fps = petalFps)
    }
}

/** Home's colours: the playing song's, held a little toward REPLAY's own twilight so a new song shifts, not replaces, the look */
fun SongColours.subtle(): SongColours = SongColours(
    lerp(SongColours.Replay.primary, primary, 0.65f),
    lerp(SongColours.Replay.secondary, secondary, 0.65f),
    lerp(SongColours.Replay.deep, deep, 0.6f),
)

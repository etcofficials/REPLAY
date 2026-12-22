// SceneMotion.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay

/**
 * When a painted scene's petals fall on Windows: for [activeMs] after the page opens, and again whenever the pointer
 * moves over the scene. A desktop window repaints whole for every frame, so petals falling all the time on a page left
 * open cost the CPU for nothing; resting keeps an idle REPLAY near 0%.
 */
class SceneMotion(private val activeMs: Long) {
    var lastStir by mutableLongStateOf(System.currentTimeMillis())
    var active by mutableStateOf(true)
    val stir: Modifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope { while (true) { if (awaitPointerEvent().type == PointerEventType.Move) { lastStir = System.currentTimeMillis(); active = true } } }
    }

    @Composable
    fun Run() {
        LaunchedEffect(lastStir) {
            active = true
            delay(activeMs)
            active = false
        }
    }
}

@Composable
fun rememberSceneMotion(activeMs: Long = Long.MAX_VALUE / 4): SceneMotion = remember { SceneMotion(activeMs) }.also { it.Run() }

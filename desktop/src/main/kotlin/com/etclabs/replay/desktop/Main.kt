// Main.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music),
// GPL-3.0. A native desktop music player: sidebar, workspace, optional queue and lyrics panel, persistent player bar.

package com.etclabs.replay.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.etclabs.replay.desktop.data.Account
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.theme.LocalTokens
import com.etclabs.replay.desktop.theme.ThemeName
import com.etclabs.replay.desktop.theme.Themes
import com.etclabs.replay.desktop.theme.colorScheme
import com.etclabs.replay.desktop.ui.AppShell
import com.etclabs.replay.desktop.ui.AppState
import com.etclabs.replay.desktop.ui.Page

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1280.dp, 820.dp))
    val state = remember { AppState() }
    var themeName by remember { mutableStateOf(runCatching { ThemeName.valueOf(Settings.get("theme", ThemeName.MIDNIGHT_DARK.name)) }.getOrDefault(ThemeName.MIDNIGHT_DARK)) }
    state.onTheme = { themeName = it; Settings.put("theme", it.name) }
    val tokens = Themes.of(themeName, isSystemInDarkTheme())

    LaunchedEffect(Unit) { if (Account.session.value != null) Library.sync() }

    Window(
        onCloseRequest = {
            // a session this PC hosts or follows is ended or left on the way out (at most 2 s), so friends aren't left waiting
            kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(2_000) { com.etclabs.replay.desktop.data.ListenTogether.stop() } }
            Player.shutdown(); exitApplication()
        },
        state = windowState,
        title = "REPLAY",
        icon = androidx.compose.ui.res.painterResource("replay.png"),
        onPreviewKeyEvent = { e ->
            if (e.type != KeyEventType.KeyDown || state.typing) return@Window false
            when {
                e.key == Key.Spacebar -> { Player.toggle(); true }
                e.isCtrlPressed && e.key == Key.DirectionRight -> { Player.next(); true }
                e.isCtrlPressed && e.key == Key.DirectionLeft -> { Player.previous(); true }
                e.isCtrlPressed && e.key == Key.DirectionUp -> { Player.setVolume(Player.volume.value + 0.05f); true }
                e.isCtrlPressed && e.key == Key.DirectionDown -> { Player.setVolume(Player.volume.value - 0.05f); true }
                e.isCtrlPressed && e.key == Key.F -> { state.go(Page.Search); state.focusSearch++; true }
                e.isCtrlPressed && e.key == Key.L -> { state.togglePanel(com.etclabs.replay.desktop.ui.Panel.Lyrics); true }
                e.isCtrlPressed && e.key == Key.Q -> { state.togglePanel(com.etclabs.replay.desktop.ui.Panel.Queue); true }
                e.isCtrlPressed && e.key == Key.S -> { Player.setShuffle(!Player.shuffle.value); true }
                e.isCtrlPressed && e.key == Key.R -> { Player.cycleRepeat(); true }
                e.isCtrlPressed && e.key == Key.B -> { state.sidebarCollapsed = !state.sidebarCollapsed; true }
                e.key == Key.Escape && state.panel != null -> { state.panel = null; true }
                else -> false
            }
        },
    ) {
        window.minimumSize = java.awt.Dimension(960, 620)
        CompositionLocalProvider(LocalTokens provides tokens) {
            MaterialTheme(colorScheme = tokens.colorScheme()) {
                val session by Account.session.collectAsState()
                if (com.etclabs.replay.desktop.data.Cloud.configured && !state.guestChosen && com.etclabs.replay.desktop.ui.welcomeNeeded(session != null)) {
                    com.etclabs.replay.desktop.ui.WelcomeScreen(state)
                } else {
                    AppShell(state)
                    // the update pop-up: checked at start, shown at most once per run, never interrupting the music
                    com.etclabs.replay.desktop.ui.UpdatePrompt(onInstallNow = { Player.shutdown(); exitApplication() })
                }
                if (state.pendingCodes.isNotEmpty()) {
                    androidx.compose.ui.window.DialogWindow(onCloseRequest = {}, title = "REPLAY: your recovery codes", resizable = false,
                        state = androidx.compose.ui.window.rememberDialogState(size = DpSize(480.dp, 380.dp))) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(tokens.background).padding(16.dp)) {
                            com.etclabs.replay.desktop.ui.RecoveryCodes(state.pendingCodes) { state.pendingCodes = emptyList() }
                        }
                    }
                }
            }
        }
    }
}

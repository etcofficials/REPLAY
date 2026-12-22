// Main.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music),
// GPL-3.0. A native desktop music player: sidebar, workspace, optional queue and lyrics panel, persistent player bar.

package com.etclabs.replay.desktop

import androidx.compose.ui.window.Tray
import androidx.compose.ui.graphics.asSkiaBitmap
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
    // pictures painted once (Home's and Search's scenes) stay on the graphics card: see PaintHooks
    com.etclabs.replay.design.PaintHooks.finished = { runCatching { it.asSkiaBitmap().setImmutable() } }
    val windowState = rememberWindowState(size = DpSize(1280.dp, 820.dp))
    val state = remember { AppState() }
    var themeName by remember { mutableStateOf(runCatching { ThemeName.valueOf(Settings.get("theme", ThemeName.MIDNIGHT_DARK.name)) }.getOrDefault(ThemeName.MIDNIGHT_DARK)) }
    state.onTheme = { themeName = it; Settings.put("theme", it.name) }
    val tokens = Themes.of(themeName, isSystemInDarkTheme())

    LaunchedEffect(Unit) { if (Account.session.value != null) Library.sync() }

    // REPLAY 2.0, from Android's background play: with "Keep playing when the window is closed" on, closing the window
    // hides it and REPLAY carries on in the system tray (Play/Pause, Next, Open, Quit); song notifications come from the
    // same tray icon. Quit from the tray ends REPLAY as closing the window always did.
    var windowVisible by remember { mutableStateOf(true) }
    @Suppress("UNUSED_VARIABLE") val prefsVersion = com.etclabs.replay.desktop.ui.DesktopPrefs.version
    val trayWanted = com.etclabs.replay.desktop.ui.DesktopPrefs.closeToTray || com.etclabs.replay.desktop.ui.DesktopPrefs.notifySongs
    val trayState = androidx.compose.ui.window.rememberTrayState()
    fun quit() {
        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(2_000) { com.etclabs.replay.desktop.data.ListenTogether.stop() } }
        Player.shutdown(); exitApplication()
    }
    if (trayWanted || !windowVisible) {
        Tray(
            icon = androidx.compose.ui.res.painterResource("replay.png"), state = trayState, tooltip = "REPLAY",
            onAction = { windowVisible = true },
            menu = {
                Item("Open REPLAY", onClick = { windowVisible = true })
                Item(if (Player.playing.value) "Pause" else "Play", onClick = { Player.toggle() })
                Item("Next song", onClick = { Player.next() })
                Separator()
                Item("Quit REPLAY", onClick = { quit() })
            },
        )
    }
    // a notification when the song changes (only while the window isn't the one in front)
    val nowQueue by Player.queue.collectAsState()
    val nowIndex by Player.index.collectAsState()
    val nowSong = nowQueue.getOrNull(nowIndex)
    LaunchedEffect(nowSong?.id) {
        val s = nowSong ?: return@LaunchedEffect
        if (com.etclabs.replay.desktop.ui.DesktopPrefs.notifySongs && (!windowVisible || !com.etclabs.replay.desktop.ui.DesktopPrefs.windowFocused)) {
            trayState.sendNotification(androidx.compose.ui.window.Notification(s.title, s.artist, androidx.compose.ui.window.Notification.Type.None))
        }
    }

    Window(
        visible = windowVisible,
        onCloseRequest = {
            if (com.etclabs.replay.desktop.ui.DesktopPrefs.closeToTray) { windowVisible = false; return@Window }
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
                e.isCtrlPressed && e.key == Key.L -> { if (state.page == Page.Lyrics) state.goBack() else state.go(Page.Lyrics); true }
                e.isCtrlPressed && e.key == Key.Q -> { state.togglePanel(com.etclabs.replay.desktop.ui.Panel.Queue); true }
                e.isCtrlPressed && e.key == Key.S -> { Player.setShuffle(!Player.shuffle.value); true }
                e.isCtrlPressed && e.key == Key.R -> { Player.cycleRepeat(); true }
                e.isCtrlPressed && e.key == Key.B -> { state.sidebarCollapsed = !state.sidebarCollapsed; true }
                e.key == Key.Escape && state.panel != null -> { state.panel = null; true }
                e.key == Key.Escape && state.canGoBack && (state.page == Page.Song || state.page == Page.Lyrics || state.page == Page.NowPlaying) -> { state.goBack(); true }
                else -> false
            }
        },
    ) {
        window.minimumSize = java.awt.Dimension(960, 620)
        // the test run (REPLAY_AUTOPILOT only): goes through the app by itself and writes what happened
        if (Autopilot.on) LaunchedEffect(Unit) { state.guestChosen = true; Autopilot.run(state, window) { Player.shutdown(); exitApplication() } }
        com.etclabs.replay.desktop.ui.DesktopPrefs.windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
        // REPLAY 2.0: the accent follows the playing song's artwork (eased over two seconds), on every page
        com.etclabs.replay.desktop.theme.SongColors.Follow()
        val songPalette by com.etclabs.replay.desktop.theme.SongColors.palette.collectAsState()
        val songAccent by androidx.compose.animation.animateColorAsState(
            androidx.compose.ui.graphics.lerp(tokens.accent, songPalette.primary, 0.7f), androidx.compose.animation.core.tween(2_000), label = "songAccent",
        )
        CompositionLocalProvider(LocalTokens provides tokens.copy(accent = songAccent)) {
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

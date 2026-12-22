// UpdateDialog.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.BuildConfig
import com.etclabs.replay.desktop.data.Updates
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch

/** why an update couldn't go ahead, in plain words */
fun updateProblem(reason: String): String = when (reason) {
    "offline" -> "Couldn't reach GitHub. Check your connection and try again."
    "checksum" -> "The download didn't match the published checksum, so it was deleted and nothing was installed. Try again."
    "size" -> "The download was incomplete. Try again; it carries on from where it stopped."
    "untrusted" -> "That download isn't from REPLAY's official releases, so it won't be used."
    else -> "The update couldn't be completed. REPLAY keeps working as it is; try again later."
}

/**
 * The update pop-up when REPLAY opens and a newer Windows release is out: versions, size, what's new, Update now and
 * Remind me later. It checks at start (at most every 12 hours, from the cached answer in between), appears at most once
 * per run, never while a reminder waits (24 hours), and never touches what's playing. Update now downloads and checks the
 * installer here, then asks once more before closing REPLAY to install it.
 */
@Composable
fun UpdatePrompt(onInstallNow: () -> Unit) {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    val state by Updates.state.collectAsState()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Updates.check(force = false) }
    val release = when (val s = state) {
        is Updates.State.Available -> s.release
        is Updates.State.Downloading -> s.release
        is Updates.State.Ready -> s.release
        is Updates.State.Failed -> s.release
        else -> null
    }
    LaunchedEffect(release?.versionCode) {
        if (release != null && !shown && Updates.shouldPrompt(release)) {
            Updates.promptedThisSession = true
            shown = true
        }
    }
    val r = release ?: return
    if (!shown) return
    val mb = String.format(java.util.Locale.US, "%.1f MB", r.size / 1_048_576.0)
    AlertDialog(
        onDismissRequest = { if (state !is Updates.State.Downloading) { Updates.remindLater(r); shown = false } },
        containerColor = t.card,
        title = { Text("REPLAY ${r.versionName} is available", color = t.ink, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.width(460.dp).heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                Text("You have ${Updates.installedName}. The new version is ${r.versionName}.  ·  Download size: $mb", color = t.inkSoft, fontSize = 13.sp)
                if (r.critical) Text(
                    "This update matters for security or compatibility. It's still your choice when to install it.",
                    color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp),
                )
                val notes = Updates.whatsNew(r.notes)
                if (notes.isNotBlank()) {
                    Text("New in this version", color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                    Text(notes, color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
                when (val s = state) {
                    is Updates.State.Downloading -> {
                        Text("Downloading… ${(s.progress * 100).toInt()}%", color = t.ink, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth(), color = t.accent, trackColor = t.control)
                    }
                    is Updates.State.Ready -> Text(
                        "Downloaded and checked. REPLAY will close, install the update and open again. Your library, playlists, settings and sign-in stay.",
                        color = t.ink, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp),
                    )
                    is Updates.State.Failed -> Text(updateProblem(s.reason), color = t.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp))
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (val s = state) {
                is Updates.State.Downloading -> TextButton(onClick = {}, enabled = false) { Text("Downloading…", color = t.inkSoft) }
                is Updates.State.Ready -> TextButton(onClick = { if (Updates.installAndRestart(s.release, s.installer)) onInstallNow() }) { Text("Install and restart", color = t.accent) }
                is Updates.State.Failed -> TextButton(onClick = { scope.launch { Updates.download(r) } }) { Text("Try again", color = t.accent) }
                else -> TextButton(onClick = { scope.launch { Updates.download(r) } }) { Text("Update now", color = t.accent) }
            }
        },
        dismissButton = {
            if (state !is Updates.State.Downloading) TextButton(onClick = { Updates.remindLater(r); shown = false }) { Text("Remind me later", color = t.inkSoft) }
        },
    )
}

/** Settings, Updates: the installed version, a manual check, beta updates, and the same download and install as the pop-up */
@Composable
fun UpdateSettings() {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    val state by Updates.state.collectAsState()
    var beta by remember { mutableStateOf(com.etclabs.replay.desktop.data.Settings.getBool("upd_beta", false)) }
    Text("Installed: REPLAY for Windows ${Updates.installedName}", color = t.ink, fontSize = 14.sp)
    val line = when (val s = state) {
        Updates.State.Idle -> "Not checked yet in this run."
        Updates.State.Checking -> "Checking for a new version…"
        Updates.State.UpToDate -> "REPLAY is up to date."
        is Updates.State.Available -> "REPLAY ${s.release.versionName} is available."
        is Updates.State.Downloading -> "Downloading REPLAY ${s.release.versionName}… ${(s.progress * 100).toInt()}%"
        is Updates.State.Ready -> "REPLAY ${s.release.versionName} is downloaded and checked."
        is Updates.State.Failed -> updateProblem(s.reason)
    }
    Text(line, color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Pill("Check for updates", primary = false, enabled = state !is Updates.State.Checking && state !is Updates.State.Downloading) { scope.launch { Updates.check(force = true) } }
        when (val s = state) {
            is Updates.State.Available -> Pill("Update now") { scope.launch { Updates.download(s.release) } }
            is Updates.State.Failed -> s.release?.let { r -> Pill("Try again") { scope.launch { Updates.download(r) } } }
            is Updates.State.Ready -> Pill("Install and restart") {
                if (Updates.installAndRestart(s.release, s.installer)) { com.etclabs.replay.desktop.media.Player.shutdown(); kotlin.system.exitProcess(0) }
            }
            else -> Unit
        }
        androidx.compose.material3.Switch(beta, onCheckedChange = { beta = it; com.etclabs.replay.desktop.data.Settings.put("upd_beta", it) })
        Text("Beta updates", color = t.inkSoft, fontSize = 13.sp)
    }
}

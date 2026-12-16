// UpdatePrompt.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.theme.LocalReplayTheme
import kotlinx.coroutines.launch

/**
 * The update pop-up, shown on Home when REPLAY opens and a newer release is waiting: the version you have and the new
 * one, the size, a short "what's new", and two choices. It appears at most once per run of the app, never while a reminder
 * is waiting (24 hours), never when the installed version is current, and it never touches playback. "Update now" starts
 * the same checked download as the update page (official release, SHA-256, signing key) and opens that page for progress
 * and the Android installer; nothing is installed without Android's own confirmation.
 */
@Composable
fun UpdatePrompt(onOpenUpdates: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val theme = LocalReplayTheme.current
    val scope = rememberCoroutineScope()
    val state by ReplayUpdates.state.collectAsState()
    val release = when (val s = state) {
        is ReplayUpdates.State.Available -> s.release
        is ReplayUpdates.State.ReadyToInstall -> s.release
        else -> null
    }
    var shown by remember { mutableStateOf(false) }
    // decided once, when the release first becomes known: a later state change (downloading) must not reopen or close it
    LaunchedEffect(release?.versionCode) {
        if (release != null && ReplayUpdates.shouldPrompt(app, release)) {
            ReplayUpdates.promptedThisSession = true
            shown = true
        }
    }
    val offered = release ?: return
    if (!shown) return

    val sizeMb = if (offered.apkSize > 0) String.format(java.util.Locale.US, "%.1f MB", offered.apkSize / 1_048_576.0) else null
    AlertDialog(
        onDismissRequest = { ReplayUpdates.remindLater(app, offered); shown = false },
        containerColor = theme.card,
        title = { Text(stringResource(R.string.etc_update_popup_title, offered.versionName), color = theme.ink, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.etc_update_popup_versions, BuildConfig.VERSION_NAME, offered.versionName), color = theme.inkSoft, fontSize = 14.sp)
                if (sizeMb != null) Text(stringResource(R.string.etc_update_popup_size, sizeMb), color = theme.inkSoft, fontSize = 14.sp)
                if (offered.critical) {
                    Text(
                        stringResource(R.string.etc_update_popup_critical),
                        color = theme.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp),
                    )
                }
                val notes = whatsNew(offered.notes)
                if (notes.isNotBlank()) {
                    Text(stringResource(R.string.etc_update_popup_whats_new), color = theme.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                    Text(notes, color = theme.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                shown = false
                // a download already on the phone goes straight to the installer on the update page; otherwise it starts now
                if (state is ReplayUpdates.State.Available) scope.launch { ReplayUpdates.download(app, offered) }
                onOpenUpdates()
            }) { Text(stringResource(R.string.etc_update_popup_now), color = theme.accent) }
        },
        dismissButton = {
            TextButton(onClick = { ReplayUpdates.remindLater(app, offered); shown = false }) {
                Text(stringResource(R.string.etc_update_popup_later), color = theme.inkSoft)
            }
        },
    )
}

/** the release notes' own bullet points, trimmed to a short list (headings and the long details at the end are left out) */
internal fun whatsNew(notes: String): String =
    notes.lineSequence()
        .map { it.trim() }
        .takeWhile { !it.startsWith("### Details") && !it.startsWith("### Updating") && !it.startsWith("### Not verified") && !it.startsWith("### Checked on") }
        .filter { it.startsWith("- ") }
        .map { "• " + it.removePrefix("- ").replace("**", "").replace("`", "") }
        .take(6)
        .joinToString("\n")

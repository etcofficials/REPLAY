// ListenPage.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Account
import com.etclabs.replay.desktop.data.ListenPreview
import com.etclabs.replay.desktop.data.ListenSync
import com.etclabs.replay.desktop.data.ListenTogether
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch

/**
 * Listen Together on Windows: host a session (anyone with the code or link follows what this PC plays) or join one from
 * a code or an invitation link, from a phone or another PC. Each device plays from its own music source; only the song,
 * position and play/pause travel.
 */
@Composable
fun ListenPage(state: AppState) {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    val session by Account.session.collectAsState()
    val mode by ListenTogether.mode.collectAsState()
    val error by ListenTogether.error.collectAsState()
    var code by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<ListenPreview?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    PageColumn {
        PageTitle("Listen Together", "Each device plays from its own music source: nothing you hear is sent to anyone.")
        if (session == null) {
            EmptyNote("Sign in to your ETC Account (Settings) to listen together with friends on Android or Windows.")
            return@PageColumn
        }
        error?.let {
            Text(it, color = t.accent, fontSize = 14.sp, modifier = Modifier.padding(bottom = 10.dp))
        }
        when (val m = mode) {
            is ListenTogether.Mode.Hosting -> Card {
                Text("You're hosting", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                val inv = m.invite
                if (inv != null) {
                    Text("Invitation code (works for 1 hour, renewed while you host)", color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(ListenSync.displayCode(inv.code), color = t.ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Pill("Copy invitation link") { copy(ListenSync.inviteUrl(inv.code)) }
                        Pill("New code", primary = false) { scope.launch { ListenTogether.newInvite() } }
                    }
                }
                val listeners = m.session.members.count { it.role != "host" && it.status == "joined" }
                Text("Listening with you: $listeners", color = t.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                m.session.members.filter { it.role != "host" && it.status == "joined" }.forEach { Text("• ${it.username}", color = t.ink, fontSize = 14.sp) }
                Spacer(Modifier.height(12.dp))
                Pill("End session", primary = false) { scope.launch { ListenTogether.stop() } }
            }
            is ListenTogether.Mode.Following -> Card {
                Text("Listening along with ${m.session.host?.username ?: "your friend"}", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Songs, play, pause and seeks follow the host. Your own controls step you out of sync until the host's next change.", color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(12.dp))
                Pill("Leave", primary = false) { scope.launch { ListenTogether.stop() } }
            }
            is ListenTogether.Mode.Waiting -> Card {
                Text("Waiting for the host to let you in…", color = t.ink, fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                Pill("Cancel", primary = false) { scope.launch { ListenTogether.stop() } }
            }
            is ListenTogether.Mode.Ended, ListenTogether.Mode.Off -> {
                if (m is ListenTogether.Mode.Ended) Text(
                    when (m.reason) { "declined" -> "The host didn't let you in."; "no_answer" -> "The host didn't answer."; else -> "The session has ended." },
                    color = t.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp),
                )
                Card {
                    Text("Host a session", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Friends follow what you play here, on their phone or PC.", color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                    Pill(if (busy) "Starting…" else "Start listening together", enabled = !busy) {
                        busy = true; ListenTogether.clearError()
                        scope.launch { ListenTogether.host(); busy = false }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Card {
                    Text("Join a friend", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Paste an invitation code or link.", color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                    OutlinedTextField(
                        code, { code = it.take(200); preview = null; previewError = null },
                        label = { Text("Code or link") }, singleLine = true,
                        modifier = Modifier.width(420.dp).onFocusChanged { state.typing = it.isFocused },
                    )
                    previewError?.let { Text(it, color = t.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                    preview?.let { p ->
                        Text(
                            buildString {
                                append("${p.hostName ?: "Someone"} is listening")
                                if (p.trackTitle != null) append(" to ${p.trackTitle} by ${p.trackArtist ?: ""}")
                                append(" · ${p.listeners} listening")
                                if (p.requireApproval) append(" · the host lets people in")
                            },
                            color = t.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                        Pill("Look up", primary = preview == null, enabled = code.isNotBlank() && !busy) {
                            scope.launch {
                                ListenTogether.preview(code).onSuccess { p ->
                                    if (p.valid) { preview = p; previewError = null } else { preview = null; previewError = "That invitation has expired or isn't valid." }
                                }.onFailure { previewError = it.message ?: "Couldn't look that up." }
                            }
                        }
                        if (preview != null) Pill(if (busy) "Joining…" else "Join", enabled = !busy) {
                            busy = true; ListenTogether.clearError()
                            scope.launch { ListenTogether.join(code); busy = false }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val t = LocalTokens.current
    Column(Modifier.width(560.dp).clip(RoundedCornerShape(18.dp)).background(t.card).border(1.dp, t.border, RoundedCornerShape(18.dp)).padding(20.dp)) { content() }
}

private fun copy(text: String) {
    runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null) }
}

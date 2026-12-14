// ListenScreens.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.listen

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

const val ListenRoute = "etc_listen"
const val ListenJoinRoute = "etc_listen_join/{code}"
fun listenJoinRoute(code: String) = "etc_listen_join/$code"

@HiltViewModel
class ListenViewModel @Inject constructor(val listen: ListenTogether) : ViewModel()

/** what to tell someone for each reason a Listen Together action didn't work */
fun listenErrorText(code: String?): Int = when (code) {
    "not_signed_in" -> R.string.etc_listen_sign_in
    "not_allowed_in_settings" -> R.string.etc_listen_err_settings
    "rate_limited" -> R.string.etc_listen_err_rate
    "invalid_invite", "invalid" -> R.string.etc_listen_err_invalid
    "invite_expired", "expired" -> R.string.etc_listen_err_expired
    "invite_revoked", "revoked" -> R.string.etc_listen_err_revoked
    "session_ended", "ended" -> R.string.etc_listen_err_ended
    "own_session" -> R.string.etc_listen_err_own
    "session_full" -> R.string.etc_listen_err_full
    "not_allowed" -> R.string.etc_listen_err_not_allowed
    else -> R.string.etc_listen_err_network
}

/** Listen Together: the privacy switch, hosting a session, and following one */
@Composable
fun ListenTogetherScreen(navController: NavController, viewModel: ListenViewModel = hiltViewModel()) {
    val listen = viewModel.listen
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by listen.mode.collectAsState()
    val error by listen.error.collectAsState()
    val discordUrl by listen.discordInviteUrl.collectAsState()
    var allowed by remember { mutableStateOf(listen.allowInvitations) }
    var approval by remember { mutableStateOf(listen.requireApproval) }
    var guestControl by remember { mutableStateOf(listen.guestsCanControl) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    ListenPage(stringResource(R.string.etc_listen_title), onBack = { navController.navigateUp() }) {
        item { Text(stringResource(R.string.etc_listen_intro), color = theme.inkSoft, fontSize = 14.sp) }
        error?.let { e -> item { Notice(stringResource(listenErrorText(e)), onDismiss = listen::clearError) } }
        when {
            !listen.available -> item { Text(stringResource(R.string.etc_listen_not_available), color = theme.inkSoft) }
            !listen.signedIn -> item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.etc_listen_sign_in), color = theme.ink)
                    Pill(stringResource(R.string.etc_blend_open_account), { navController.navigate(com.mochyy.mochymusic.etc.account.EtcAccountRoute) })
                }
            }
            else -> when (val m = mode) {
                is ListenMode.Hosting -> {
                    item { Section(stringResource(R.string.etc_listen_hosting)) }
                    item {
                        Card {
                            val invite = m.invite
                            if (invite != null && m.session.invitationsOpen) {
                                Text(stringResource(R.string.etc_listen_code_label), color = theme.inkSoft, fontSize = 13.sp)
                                Text(ListenSync.displayCode(invite.code), color = theme.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Pill(stringResource(R.string.etc_listen_share), {
                                        val text = context.getString(R.string.etc_listen_share_text, ListenSync.inviteUrl(invite.code), ListenSync.displayCode(invite.code))
                                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                                    })
                                    Pill(stringResource(R.string.etc_listen_new_code), { scope.launch { listen.newInvite() } }, primary = false)
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    stringResource(if (discordUrl != null) R.string.etc_listen_discord_on else R.string.etc_listen_discord_off),
                                    color = theme.inkSoft, fontSize = 13.sp,
                                )
                                if (m.hasSong && !m.shareable) Text(stringResource(R.string.etc_listen_not_shareable), color = theme.inkSoft, fontSize = 13.sp)
                            } else {
                                Text(stringResource(R.string.etc_listen_invites_closed), color = theme.inkSoft)
                            }
                        }
                    }
                    item {
                        Card {
                            Toggle(stringResource(R.string.etc_listen_invites_open), m.session.invitationsOpen) { on -> scope.launch { listen.setInvitationsOpen(on) } }
                            Toggle(stringResource(R.string.etc_listen_approval), m.session.requireApproval) { on -> scope.launch { listen.setRequireApproval(on) } }
                            Toggle(stringResource(R.string.etc_listen_guest_control), m.session.guestsCanControl) { on -> scope.launch { listen.setGuestsCanControl(on) } }
                        }
                    }
                    val guests = m.session.members.filter { it.role == "guest" }
                    item { Section(stringResource(R.string.etc_listen_listeners, guests.count { it.status == "joined" })) }
                    if (guests.isEmpty()) item { Text(stringResource(R.string.etc_listen_no_listeners), color = theme.inkSoft, fontSize = 14.sp) }
                    guests.forEach { person ->
                        item(person.userId ?: person.username) {
                            PersonRow(person) {
                                val id = person.userId ?: return@PersonRow
                                if (person.status == "pending") {
                                    Pill(stringResource(R.string.etc_listen_let_in), { scope.launch { listen.respond(id, true) } })
                                    Spacer(Modifier.width(6.dp))
                                    Pill(stringResource(R.string.etc_listen_decline), { scope.launch { listen.respond(id, false) } }, primary = false)
                                } else {
                                    Pill(stringResource(R.string.etc_listen_remove), { scope.launch { listen.remove(id) } }, primary = false)
                                }
                            }
                        }
                    }
                    item { Pill(stringResource(R.string.etc_listen_end), { scope.launch { listen.endHosting() } }, modifier = Modifier.fillMaxWidth(), primary = false) }
                }
                is ListenMode.Waiting -> {
                    item { Card { Text(stringResource(R.string.etc_listen_waiting), color = theme.ink) } }
                    item { Pill(stringResource(R.string.etc_listen_leave), { scope.launch { listen.leave() } }, modifier = Modifier.fillMaxWidth(), primary = false) }
                }
                is ListenMode.Following -> {
                    item { Section(stringResource(R.string.etc_listen_following, m.session.host?.username.orEmpty())) }
                    item {
                        Card {
                            val track = m.session.state.track
                            if (track == null) Text(stringResource(R.string.etc_listen_host_idle), color = theme.inkSoft)
                            else TrackRow(track.title, track.artist, track.artwork)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(if (m.inSync) R.string.etc_listen_in_sync else R.string.etc_listen_out_of_sync),
                                color = theme.inkSoft, fontSize = 13.sp,
                            )
                            if (!m.inSync) {
                                Spacer(Modifier.height(8.dp))
                                Pill(stringResource(R.string.etc_listen_sync_again), { scope.launch { listen.syncAgain() } })
                            }
                            Text(
                                stringResource(if (m.session.guestsCanControl) R.string.etc_listen_you_can_control else R.string.etc_listen_host_controls),
                                color = theme.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    item { Pill(stringResource(R.string.etc_listen_leave), { scope.launch { listen.leave() } }, modifier = Modifier.fillMaxWidth(), primary = false) }
                }
                is ListenMode.Ended -> {
                    item {
                        Card {
                            Text(stringResource(when (m.reason) {
                                "removed" -> R.string.etc_listen_ended_removed
                                "rejected" -> R.string.etc_listen_ended_rejected
                                else -> R.string.etc_listen_ended
                            }), color = theme.ink)
                        }
                    }
                    item { Pill(stringResource(android.R.string.ok), { listen.dismissEnded() }) }
                }
                ListenMode.Off -> {
                    item {
                        Card {
                            Toggle(stringResource(R.string.etc_listen_allow), allowed) { on -> listen.allowInvitations = on; allowed = on }
                            Text(stringResource(R.string.etc_listen_allow_sub), color = theme.inkSoft, fontSize = 13.sp)
                            if (allowed) {
                                Toggle(stringResource(R.string.etc_listen_approval), approval) { on -> listen.requireApproval = on; approval = on }
                                Toggle(stringResource(R.string.etc_listen_guest_control), guestControl) { on -> listen.guestsCanControl = on; guestControl = on }
                            }
                        }
                    }
                    item {
                        Pill(
                            stringResource(R.string.etc_listen_start),
                            { busy = true; scope.launch { listen.startHosting(); busy = false } },
                            modifier = Modifier.fillMaxWidth(), enabled = allowed && !busy,
                        )
                    }
                    item { Section(stringResource(R.string.etc_listen_join_title)) }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = code, onValueChange = { code = it.filter(Char::isLetterOrDigit).take(10).uppercase() },
                                label = { Text(stringResource(R.string.etc_listen_have_code)) }, singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            Pill(stringResource(R.string.etc_listen_open_code), { ListenSync.normalizeCode(code)?.let { navController.navigate(listenJoinRoute(it)) } }, enabled = ListenSync.normalizeCode(code) != null)
                        }
                    }
                }
            }
        }
    }
}

/**
 * What an invitation leads to: the host, what they're playing and how many are listening, with Join and Not now.
 * Nothing joins until Join is tapped.
 */
@Composable
fun ListenJoinScreen(navController: NavController, code: String?, viewModel: ListenViewModel = hiltViewModel()) {
    val listen = viewModel.listen
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val scope = rememberCoroutineScope()
    val normalized: String? = remember(code) { code?.let { ListenSync.normalizeCode(it) } }
    var attempt by remember { mutableStateOf(0) }
    var joining by remember { mutableStateOf(false) }
    val error by listen.error.collectAsState()
    val preview by produceState<Result<ListenPreview>?>(null, normalized, attempt) {
        value = null
        value = when {
            normalized == null -> Result.failure(ListenException("invalid", "invalid"))
            !listen.signedIn -> Result.failure(ListenException("not_signed_in", "sign in"))
            else -> runCatching { listen.preview(normalized) }
        }
    }

    ListenPage(stringResource(R.string.etc_listen_invite_title), onBack = { navController.navigateUp() }) {
        val p = preview
        when {
            p == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = theme.accent) } }
            p.isFailure -> item {
                val failure = p.exceptionOrNull() as? ListenException
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(listenErrorText(failure?.code)), color = theme.ink)
                    if (failure?.code == "not_signed_in") {
                        Pill(stringResource(R.string.etc_blend_open_account), { navController.navigate(com.mochyy.mochymusic.etc.account.EtcAccountRoute) })
                    } else if (failure?.code != "invalid") {
                        Pill(stringResource(R.string.etc_home_retry), { attempt++ }, primary = false)
                    }
                }
            }
            else -> {
                val v = p.getOrThrow()
                if (!v.valid) {
                    item { Text(stringResource(listenErrorText(v.reason)), color = theme.ink) }
                } else {
                    item {
                        Card {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(v.hostAvatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(CircleShape).background(theme.card))
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(v.hostName.orEmpty(), color = theme.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Text(stringResource(R.string.etc_listen_invites_you), color = theme.inkSoft, fontSize = 14.sp)
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            if (v.trackTitle != null) TrackRow(v.trackTitle, v.trackArtist.orEmpty(), v.trackArtwork)
                            else Text(stringResource(R.string.etc_listen_host_idle), color = theme.inkSoft)
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(R.string.etc_listen_listener_count, v.listeners), color = theme.inkSoft, fontSize = 13.sp)
                            if (v.requireApproval) Text(stringResource(R.string.etc_listen_needs_approval), color = theme.inkSoft, fontSize = 13.sp)
                        }
                    }
                    error?.let { e -> item { Notice(stringResource(listenErrorText(e)), onDismiss = listen::clearError) } }
                    when {
                        v.isHost -> item { Text(stringResource(R.string.etc_listen_err_own), color = theme.inkSoft) }
                        else -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Pill(
                                    stringResource(if (v.alreadyJoined) R.string.etc_listen_rejoin else R.string.etc_listen_join),
                                    {
                                        joining = true
                                        scope.launch {
                                            if (listen.join(normalized!!)) navController.navigate(ListenRoute) { popUpTo(ListenJoinRoute) { inclusive = true } }
                                            joining = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(), enabled = !joining,
                                )
                                Pill(stringResource(R.string.etc_listen_not_now), { navController.navigateUp() }, modifier = Modifier.fillMaxWidth(), primary = false)
                                Text(stringResource(R.string.etc_listen_join_note), color = theme.inkSoft, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- small pieces

@Composable
private fun ListenPage(title: String, onBack: () -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    Column(Modifier.fillMaxSize().background(theme.background)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 12.dp, end = 20.dp, bottom = 8.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack)) {
                androidx.compose.foundation.Image(painterResource(R.drawable.arrow_back), stringResource(R.string.back_button_desc), colorFilter = ColorFilter.tint(theme.ink), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(title, color = theme.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
            content = content,
        )
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(theme.card).padding(18.dp)) { content() }
}

@Composable
private fun Section(text: String) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Text(text, color = theme.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun Toggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp)) {
        Text(text, color = theme.ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(50))
            .background(if (primary) theme.accent.copy(alpha = if (enabled) 1f else 0.4f) else Color.White.copy(alpha = 0.08f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
    ) { Text(text, color = if (primary) Color(0xFF14101A) else theme.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
private fun Notice(text: String, onDismiss: () -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(theme.card).clickable(onClick = onDismiss).padding(14.dp)) {
        Text(text, color = theme.ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text("✕", color = theme.inkSoft, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun TrackRow(title: String, artist: String, artwork: String?) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(artwork, null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(theme.background))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = theme.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = theme.inkSoft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PersonRow(person: ListenPerson, actions: @Composable () -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        AsyncImage(person.avatarUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(CircleShape).background(theme.card))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(person.username, color = theme.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (person.status == "pending") Text(stringResource(R.string.etc_listen_asking), color = theme.inkSoft, fontSize = 12.sp)
        }
        actions()
    }
}

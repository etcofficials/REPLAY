// EtcAccountScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.content.ActivityNotFoundException
import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.sync.SyncStatus
import com.mochyy.mochymusic.ui.component.SettingsGroup
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationPageSubtitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val EtcAccountRoute = "etc_account"

/** Settings, REPLAY Account: optional Google sign-in, REPLAY Cloud sync, and every way to leave again. */
@Composable
fun EtcAccountScreen(
    navController: NavController,
    viewModel: EtcAccountViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by viewModel.session.collectAsState()
    val signIn by viewModel.signIn.collectAsState()
    val status by viewModel.status.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val syncOn by viewModel.syncOn.collectAsState()
    val prompt by viewModel.prompt.collectAsState()
    val message by viewModel.message.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val legacy by viewModel.legacy.collectAsState()
    val replayListeningMs by viewModel.replayListeningMs.collectAsState()
    var restoringLegacy by remember { mutableStateOf(false) }

    // the first time an account is signed in on this phone, ask whether to back up or merge
    var wasSignedIn by remember { mutableStateOf(session != null) }
    LaunchedEffect(session?.userId) {
        if (session != null) {
            viewModel.refreshProfile()
            if (!wasSignedIn && !syncOn) viewModel.offerSync()
        }
        wasSignedIn = session != null
    }
    LaunchedEffect(signIn) {
        (signIn as? EtcSignIn.Failed)?.let {
            Toast.makeText(context, it.message, Toast.LENGTH_LONG).show()
            viewModel.dismissProblem()
        }
    }
    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.consumeMessage()
        }
    }
    // back from the browser without an answer: give the redirect a moment, then the button goes back to normal
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            delay(1_500)
            viewModel.cancelWaiting()
        }
    }

    fun openSignIn() {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, viewModel.signInUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            viewModel.cancelWaiting()
            Toast.makeText(context, context.getString(R.string.etc_account_no_browser), Toast.LENGTH_LONG).show()
        }
    }

    SubSettingsScaffold(title = stringResource(R.string.etc_account), onBack = { navController.navigateUp() }) {
        IntegrationPageSubtitle(stringResource(R.string.etc_account_subtitle))

        if (!viewModel.isConfigured) {
            // no REPLAY Cloud project in this build: what's missing, instead of a sign-in button that can't work
            com.mochyy.mochymusic.etc.settings.GoogleAwaitingCard()
            return@SubSettingsScaffold
        }

        val current = session
        if (current == null) {
            SettingsGroup(
                items = listOf(
                    SettingsItem(
                        icon = painterResource(R.drawable.person),
                        title = {
                            Text(
                                stringResource(
                                    when (signIn) {
                                        EtcSignIn.InBrowser -> R.string.etc_account_waiting_browser
                                        EtcSignIn.Finishing -> R.string.etc_account_signing_in
                                        else -> R.string.etc_account_continue_google
                                    },
                                ),
                            )
                        },
                        descriptionText = stringResource(R.string.etc_account_continue_google_desc),
                        enabled = signIn == EtcSignIn.Idle || signIn is EtcSignIn.Failed,
                        onClick = ::openSignIn,
                    ),
                    SettingsItem(
                        icon = painterResource(R.drawable.cloud),
                        title = { Text(stringResource(R.string.etc_cloud_what)) },
                        onClick = { viewModel.ask(EtcAccountPrompt.WhatIsKept) },
                    ),
                ),
            )
        } else {
            ProfileCard(current)
            Spacer(Modifier.height(12.dp))

            val guarded = status as? SyncStatus.Guarded
            SettingsGroup(
                title = stringResource(R.string.etc_cloud),
                items = listOf(
                    SettingsItem(
                        icon = painterResource(R.drawable.cloud),
                        title = { Text(stringResource(R.string.etc_cloud_sync)) },
                        descriptionText = statusLine(status, pending, syncOn, viewModel.lastSyncMs)
                            ?: stringResource(R.string.etc_cloud_sync_desc),
                        trailingContent = {
                            Switch(checked = syncOn, enabled = !busy, onCheckedChange = { on -> if (on) viewModel.offerSync() else viewModel.turnSyncOff() })
                        },
                        onClick = { if (!busy) { if (syncOn) viewModel.turnSyncOff() else viewModel.offerSync() } },
                    ),
                    SettingsItem(
                        icon = painterResource(R.drawable.sync),
                        title = { Text(stringResource(R.string.etc_cloud_sync_now)) },
                        enabled = syncOn && !busy && status != SyncStatus.Running,
                        trailingContent = if (busy || status == SyncStatus.Running) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }) else null,
                        onClick = viewModel::syncNow,
                    ),
                    SettingsItem(
                        icon = painterResource(R.drawable.settings),
                        title = { Text(stringResource(R.string.etc_cloud_restore_settings)) },
                        descriptionText = stringResource(R.string.etc_cloud_restore_settings_desc),
                        enabled = !busy,
                        onClick = {
                            viewModel.restoreSettings(
                                context.getString(R.string.etc_cloud_restored_settings),
                                context.getString(R.string.etc_cloud_no_settings),
                            )
                        },
                    ),
                    SettingsItem(
                        icon = painterResource(R.drawable.info),
                        title = { Text(stringResource(R.string.etc_cloud_what)) },
                        onClick = { viewModel.ask(EtcAccountPrompt.WhatIsKept) },
                    ),
                ),
            )

            Spacer(Modifier.height(12.dp))
            val owned = legacy
            SettingsGroup(
                title = stringResource(R.string.etc_account_listening),
                items = listOf(
                    SettingsItem(
                        icon = painterResource(R.drawable.history),
                        title = { Text(stringResource(R.string.etc_account_total)) },
                        descriptionText = if (owned != null) {
                            stringResource(
                                R.string.etc_account_total_with_legacy,
                                hoursMinutes(replayListeningMs + owned.listeningMs), hoursMinutes(owned.listeningMs), owned.sourceApp, owned.sourceVersion,
                            )
                        } else hoursMinutes(replayListeningMs),
                    ),
                    if (owned != null) SettingsItem(
                        icon = painterResource(R.drawable.person),
                        title = { Text(owned.username) },
                        descriptionText = stringResource(R.string.etc_legacy_restored_desc, owned.username, hoursMinutes(owned.listeningMs), owned.sourceApp, owned.sourceVersion),
                    ) else SettingsItem(
                        icon = painterResource(R.drawable.restore),
                        title = { Text(stringResource(R.string.etc_legacy_restore)) },
                        descriptionText = stringResource(R.string.etc_legacy_restore_desc),
                        enabled = !busy,
                        onClick = { restoringLegacy = true },
                    ),
                ),
            )

            if (guarded != null) {
                Spacer(Modifier.height(12.dp))
                SettingsGroup(
                    title = stringResource(R.string.etc_cloud_guard_title),
                    items = listOf(
                        SettingsItem(title = { Text(stringResource(R.string.etc_cloud_guard_body, guarded.missing)) }),
                        SettingsItem(title = { Text(stringResource(R.string.etc_cloud_guard_restore)) }, onClick = { viewModel.restoreGuarded(guarded.kind) }),
                        SettingsItem(title = { Text(stringResource(R.string.etc_cloud_guard_delete)) }, onClick = viewModel::confirmGuardedDeletes),
                    ),
                )
            }

            Spacer(Modifier.height(12.dp))
            SettingsGroup(
                title = stringResource(R.string.etc_account_section),
                items = listOf(
                    SettingsItem(
                        icon = painterResource(R.drawable.logout),
                        title = { Text(stringResource(R.string.etc_account_sign_out)) },
                        descriptionText = stringResource(R.string.etc_account_sign_out_desc),
                        enabled = !busy,
                        onClick = viewModel::signOut,
                    ),
                    SettingsItem(
                        icon = painterResource(R.drawable.logout),
                        title = { Text(stringResource(R.string.etc_account_disconnect)) },
                        descriptionText = stringResource(R.string.etc_account_disconnect_desc),
                        enabled = !busy,
                        onClick = viewModel::disconnect,
                    ),
                    SettingsItem(
                        icon = painterResource(R.drawable.delete),
                        title = { Text(stringResource(R.string.etc_cloud_delete)) },
                        descriptionText = stringResource(R.string.etc_cloud_delete_desc),
                        enabled = !busy,
                        onClick = { viewModel.ask(EtcAccountPrompt.ConfirmDeleteCloud) },
                    ),
                    SettingsItem(
                        icon = painterResource(R.drawable.delete),
                        title = { Text(stringResource(R.string.etc_account_delete), color = MaterialTheme.colorScheme.error) },
                        descriptionText = stringResource(R.string.etc_account_delete_desc),
                        enabled = !busy,
                        onClick = { viewModel.ask(EtcAccountPrompt.ConfirmDeleteAccount) },
                    ),
                ),
            )
        }
        Spacer(Modifier.height(32.dp))
    }

    prompt?.let { asked -> PromptDialog(asked, viewModel) }
    if (restoringLegacy) LegacyRestoreDialog(onDismiss = { restoringLegacy = false })
}

@Composable
private fun ProfileCard(session: EtcSession) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AsyncImage(
            model = session.avatarUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            placeholder = painterResource(R.drawable.person),
            error = painterResource(R.drawable.person),
            modifier = Modifier.size(56.dp).clip(CircleShape),
        )
        Column(Modifier.weight(1f)) {
            Text(session.name ?: session.email ?: stringResource(R.string.etc_account), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            session.email?.takeIf { it != session.name }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text(stringResource(R.string.etc_account_status_google), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            session.createdAt?.take(10)?.let { Text(stringResource(R.string.etc_account_member_since, it), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun statusLine(status: SyncStatus, pending: Int, on: Boolean, lastSyncMs: Long): String? {
    if (!on) return null
    return when (status) {
        SyncStatus.Running -> stringResource(R.string.etc_cloud_status_running)
        is SyncStatus.Failed -> stringResource(R.string.etc_cloud_status_failed, status.message)
        is SyncStatus.Guarded -> stringResource(R.string.etc_cloud_guard_title)
        else -> when {
            pending > 0 -> stringResource(R.string.etc_cloud_status_pending, pending)
            lastSyncMs > 0 -> stringResource(R.string.etc_cloud_status_done, DateUtils.getRelativeTimeSpanString(lastSyncMs).toString())
            else -> stringResource(R.string.etc_cloud_status_never)
        }
    }
}

@Composable
internal fun PromptDialog(prompt: EtcAccountPrompt, viewModel: EtcAccountViewModel) {
    val context = LocalContext.current
    val (title, body, yes) = when (prompt) {
        EtcAccountPrompt.FirstBackup -> Triple(
            stringResource(R.string.etc_cloud_first_backup_title), stringResource(R.string.etc_cloud_first_backup_body), stringResource(R.string.etc_cloud_first_backup_yes),
        )
        is EtcAccountPrompt.Merge -> Triple(
            stringResource(R.string.etc_cloud_found_title),
            stringResource(
                R.string.etc_cloud_found_body,
                prompt.summary.playlists, prompt.summary.favorites, prompt.summary.albums, prompt.summary.artists, prompt.summary.plays, prompt.summary.devices,
            ),
            stringResource(R.string.etc_cloud_found_yes),
        )
        EtcAccountPrompt.ConfirmDeleteCloud -> Triple(stringResource(R.string.etc_cloud_delete), stringResource(R.string.etc_cloud_delete_confirm), stringResource(R.string.etc_confirm))
        EtcAccountPrompt.ConfirmDeleteAccount -> Triple(stringResource(R.string.etc_account_delete), stringResource(R.string.etc_account_delete_confirm), stringResource(R.string.etc_confirm))
        EtcAccountPrompt.WhatIsKept -> Triple(stringResource(R.string.etc_cloud_what), stringResource(R.string.etc_cloud_what_body), null)
    }
    AlertDialog(
        onDismissRequest = viewModel::dismissPrompt,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(body) } },
        confirmButton = {
            if (yes != null) {
                TextButton(
                    onClick = {
                        when (prompt) {
                            EtcAccountPrompt.FirstBackup, is EtcAccountPrompt.Merge -> viewModel.turnSyncOn()
                            EtcAccountPrompt.ConfirmDeleteCloud -> viewModel.deleteCloudData(context.getString(R.string.etc_cloud_deleted))
                            EtcAccountPrompt.ConfirmDeleteAccount -> viewModel.deleteAccount(context.getString(R.string.etc_account_deleted))
                            EtcAccountPrompt.WhatIsKept -> viewModel.dismissPrompt()
                        }
                    },
                ) {
                    Text(
                        yes,
                        color = if (prompt is EtcAccountPrompt.ConfirmDeleteCloud || prompt is EtcAccountPrompt.ConfirmDeleteAccount) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                TextButton(onClick = viewModel::dismissPrompt) { Text(stringResource(R.string.etc_migration_ok)) }
            }
        },
        dismissButton = if (yes != null) ({ TextButton(onClick = viewModel::dismissPrompt) { Text(stringResource(if (prompt is EtcAccountPrompt.FirstBackup || prompt is EtcAccountPrompt.Merge) R.string.etc_cloud_not_now else R.string.etc_cancel)) } }) else null,
    )
}

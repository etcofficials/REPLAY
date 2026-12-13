// LegacyRestore.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** "12 h 5 min" */
@Composable
fun hoursMinutes(ms: Long): String {
    val minutes = (ms / 60_000L).coerceAtLeast(0L)
    return stringResource(R.string.etc_hours_minutes, (minutes / 60L).toInt(), (minutes % 60L).toInt())
}

private enum class Stage { Name, Code, Done }

/**
 * Restoring a reserved legacy profile: the name first (the server says whether it's reserved and still waiting),
 * then the recovery code, which only the server checks. The code is never kept: it goes to the server once and the
 * field is cleared.
 */
@Composable
fun LegacyRestoreDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val legacy = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, EtcEntryPoint::class.java).etcLegacy()
    }
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(Stage.Name) }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableStateOf<LegacyProfile?>(null) }

    fun failure(e: Exception) = resources.getString(R.string.etc_legacy_failed, e.message ?: e.javaClass.simpleName)

    fun lookUp() {
        if (name.isBlank() || busy) return
        busy = true
        note = null
        scope.launch {
            try {
                when (legacy.lookUp(name)) {
                    LegacyLookup.Waiting -> stage = Stage.Code
                    LegacyLookup.NotReserved -> note = resources.getString(R.string.etc_legacy_not_reserved)
                    LegacyLookup.ClaimedByAnother -> note = resources.getString(R.string.etc_legacy_claimed_other)
                    LegacyLookup.Locked -> note = resources.getString(R.string.etc_legacy_locked)
                    LegacyLookup.AlreadyYours -> {
                        legacy.refresh()
                        note = resources.getString(R.string.etc_legacy_yours)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = failure(e)
            } finally {
                busy = false
            }
        }
    }

    fun claim() {
        if (code.isBlank() || busy) return
        busy = true
        note = null
        val typed = code
        code = ""
        scope.launch {
            try {
                when (val result = legacy.claim(name, typed)) {
                    is LegacyClaim.Restored -> {
                        restored = result.profile
                        stage = Stage.Done
                    }
                    is LegacyClaim.Refused -> note = resources.getString(
                        when (result.reason) {
                            "wrong_code" -> R.string.etc_legacy_wrong
                            "rate_limited" -> R.string.etc_legacy_rate_limited
                            "locked" -> R.string.etc_legacy_locked
                            "already_claimed" -> R.string.etc_legacy_claimed_other
                            "account_has_one" -> R.string.etc_legacy_account_has_one
                            else -> R.string.etc_legacy_not_reserved
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = failure(e)
            } finally {
                busy = false
            }
        }
    }

    val done = restored
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.etc_legacy_restore)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (stage) {
                    Stage.Name -> {
                        Text(stringResource(R.string.etc_legacy_restore_desc))
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(40) },
                            label = { Text(stringResource(R.string.etc_legacy_name)) },
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Stage.Code -> {
                        Text(stringResource(R.string.etc_legacy_enter_code, name.trim()))
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.take(64) },
                            label = { Text(stringResource(R.string.etc_legacy_code)) },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Stage.Done -> if (done != null) {
                        Text(stringResource(R.string.etc_legacy_done, hoursMinutes(done.listeningMs), done.sourceApp, done.sourceVersion))
                    }
                }
                if (busy) CircularProgressIndicator()
                note?.let { Text(it) }
            }
        },
        confirmButton = {
            when (stage) {
                Stage.Name -> TextButton(enabled = !busy && name.isNotBlank(), onClick = ::lookUp) { Text(stringResource(R.string.etc_legacy_next)) }
                Stage.Code -> TextButton(enabled = !busy && code.isNotBlank(), onClick = ::claim) { Text(stringResource(R.string.etc_legacy_restore_button)) }
                Stage.Done -> TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_migration_ok)) }
            }
        },
        dismissButton = if (stage != Stage.Done) ({ TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.etc_cancel)) } }) else null,
    )
}

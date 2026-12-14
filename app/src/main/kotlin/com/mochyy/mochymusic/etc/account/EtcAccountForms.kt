// EtcAccountForms.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay

/**
 * Whether [username] is free in REPLAY Cloud, asked a moment after typing stops. A build without REPLAY Cloud
 * answers NotChecked straight away, and an empty or rule-breaking name isn't asked about.
 */
@Composable
fun rememberUsernameAvailability(username: String): UsernameAvailability {
    val context = LocalContext.current
    val account = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, EtcEntryPoint::class.java).etcAccount()
    }
    var state by remember { mutableStateOf(UsernameAvailability.NotChecked) }
    LaunchedEffect(username) {
        if (username.isBlank() || !account.isConfigured || UsernameRules.check(username) != null) {
            state = UsernameAvailability.NotChecked
            return@LaunchedEffect
        }
        state = UsernameAvailability.Checking
        delay(450)
        state = account.usernameAvailability(username)
    }
    return state
}

/**
 * What to say under a username being chosen for a new account. The cases stay apart: a name kept for REPLAY and ETC
 * Labs (reserved), a name an account already has (taken, which may be the person's own, so signing in is offered next
 * to it), a name that breaks the rules, and one that's free.
 */
@Composable
fun usernameStatusText(name: String, problem: UsernameProblem?, availability: UsernameAvailability): String {
    if (name.isEmpty()) return stringResource(R.string.etc_username_rules)
    return when (problem) {
        UsernameProblem.TooShort -> stringResource(R.string.etc_username_short)
        UsernameProblem.TooLong -> stringResource(R.string.etc_username_long)
        UsernameProblem.BadCharacters -> stringResource(R.string.etc_username_chars)
        UsernameProblem.BadEdges -> stringResource(R.string.etc_username_edges)
        UsernameProblem.Reserved -> stringResource(R.string.etc_username_reserved)
        null -> when (availability) {
            UsernameAvailability.Checking -> stringResource(R.string.etc_username_checking)
            UsernameAvailability.Available -> stringResource(R.string.etc_username_available)
            UsernameAvailability.Taken -> stringResource(R.string.etc_username_taken)
            UsernameAvailability.Reserved -> stringResource(R.string.etc_username_reserved)
            UsernameAvailability.Offline -> stringResource(R.string.etc_username_offline)
            UsernameAvailability.NotChecked -> stringResource(R.string.etc_username_local)
        }
    }
}

/** true when a name can't be registered: it breaks the rules, an account has it, or it's reserved */
fun usernameUnusable(problem: UsernameProblem?, availability: UsernameAvailability): Boolean =
    problem != null || availability == UsernameAvailability.Taken || availability == UsernameAvailability.Reserved

private enum class Form { Create, SignIn, Recover }

/**
 * Signed out: create an ETC Account (username, password twice, an optional email for recovery) or sign in, and a way
 * back in with a recovery code when the password is forgotten. Nothing here is needed to use REPLAY.
 */
@Composable
internal fun SignedOutAccount(viewModel: EtcAccountViewModel) {
    val busy by viewModel.busy.collectAsState()
    var form by remember { mutableStateOf(Form.Create) }
    var username by remember { mutableStateOf(viewModel.localUsername) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    val problem = UsernameRules.check(username)
    val availability = rememberUsernameAvailability(if (form == Form.Create && problem == null) username else "")
    val recovered = stringResource(R.string.etc_acc_recovered)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text(stringResource(R.string.etc_acc_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (form != Form.Recover) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = form == Form.Create, onClick = { form = Form.Create }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text(stringResource(R.string.etc_acc_create))
                }
                SegmentedButton(selected = form == Form.SignIn, onClick = { form = Form.SignIn }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text(stringResource(R.string.etc_acc_sign_in))
                }
            }
        } else {
            Text(stringResource(R.string.etc_acc_recover_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        OutlinedTextField(
            value = username,
            onValueChange = { username = it.take(UsernameRules.MaxLength + 4) },
            label = { Text(stringResource(R.string.etc_acc_username)) },
            singleLine = true,
            isError = form == Form.Create && username.isNotEmpty() && usernameUnusable(problem, availability),
            supportingText = if (form == Form.Create) ({
                Column {
                    Text(
                        if (availability == UsernameAvailability.NotChecked && problem == null && username.isNotEmpty()) stringResource(R.string.etc_username_rules)
                        else usernameStatusText(username, problem, availability),
                    )
                    // the name has an account: it may be this person's, so signing in is one tap away
                    if (problem == null && availability == UsernameAvailability.Taken) {
                        TextButton(onClick = { form = Form.SignIn; confirm = "" }) { Text(stringResource(R.string.etc_acc_sign_in_instead)) }
                    }
                }
            }) else null,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth(),
        )
        if (form == Form.Recover) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.uppercase().take(16) },
                label = { Text(stringResource(R.string.etc_acc_recovery_code)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it.take(128) },
            label = { Text(stringResource(if (form == Form.Recover) R.string.etc_acc_new_password else R.string.etc_acc_password)) },
            singleLine = true,
            visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
            supportingText = if (form != Form.SignIn) ({ Text(stringResource(R.string.etc_acc_password_rule)) }) else null,
            trailingIcon = { TextButton(onClick = { shown = !shown }) { Text(stringResource(if (shown) R.string.etc_acc_hide else R.string.etc_acc_show)) } },
            modifier = Modifier.fillMaxWidth(),
        )
        if (form == Form.Create || form == Form.Recover) {
            OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it.take(128) },
                label = { Text(stringResource(R.string.etc_acc_password_again)) },
                singleLine = true,
                isError = confirm.isNotEmpty() && confirm != password,
                visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (form == Form.Create) {
            OutlinedTextField(
                value = email,
                onValueChange = { email = it.take(200) },
                label = { Text(stringResource(R.string.etc_acc_email_optional)) },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.etc_acc_email_desc)) },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val ready = when (form) {
            Form.Create -> !usernameUnusable(problem, availability) && password.length >= 8 && confirm == password
            Form.SignIn -> username.isNotBlank() && password.isNotEmpty()
            Form.Recover -> username.isNotBlank() && code.length >= 12 && password.length >= 8 && confirm == password
        }
        Button(
            enabled = ready && !busy,
            onClick = {
                when (form) {
                    Form.Create -> viewModel.register(username, password, email.takeIf { it.isNotBlank() })
                    Form.SignIn -> viewModel.signIn(username, password)
                    Form.Recover -> viewModel.recover(username, code, password, recovered)
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            if (busy) CircularProgressIndicator(Modifier.height(20.dp), strokeWidth = 2.dp)
            else Text(stringResource(when (form) {
                Form.Create -> R.string.etc_acc_create
                Form.SignIn -> R.string.etc_acc_sign_in
                Form.Recover -> R.string.etc_acc_recover_button
            }))
        }
        Row {
            if (form == Form.SignIn) TextButton(onClick = { form = Form.Recover; password = ""; confirm = "" }) { Text(stringResource(R.string.etc_acc_forgot)) }
            if (form == Form.Recover) TextButton(onClick = { form = Form.SignIn; password = ""; confirm = ""; code = "" }) { Text(stringResource(R.string.etc_cancel)) }
        }
    }
}

/** the new account's recovery codes, once: copy them somewhere safe, they're how the account comes back without a password */
@Composable
internal fun RecoveryCodesDialog(codes: List<String>, onSaved: () -> Unit) {
    val context = LocalContext.current
    val copied = stringResource(R.string.etc_acc_codes_copied)
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.etc_acc_codes_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.etc_acc_codes_body))
                Spacer(Modifier.height(4.dp))
                codes.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium) }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("REPLAY recovery codes", codes.joinToString("\n")))
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            }) { Text(stringResource(R.string.etc_acc_copy)) }
        },
        confirmButton = { TextButton(onClick = onSaved) { Text(stringResource(R.string.etc_acc_codes_saved)) } },
    )
}

@Composable
internal fun ChangePasswordDialog(viewModel: EtcAccountViewModel, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val done = stringResource(R.string.etc_acc_password_changed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etc_acc_change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = password, onValueChange = { password = it.take(128) },
                    label = { Text(stringResource(R.string.etc_acc_new_password)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    supportingText = { Text(stringResource(R.string.etc_acc_password_rule)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                OutlinedTextField(
                    value = confirm, onValueChange = { confirm = it.take(128) },
                    label = { Text(stringResource(R.string.etc_acc_password_again)) }, singleLine = true,
                    isError = confirm.isNotEmpty() && confirm != password,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = password.length >= 8 && confirm == password, onClick = { viewModel.changePassword(password, done); onDismiss() }) {
                Text(stringResource(R.string.etc_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_cancel)) } },
    )
}

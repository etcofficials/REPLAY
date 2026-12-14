// REPLAY's account pages in setup (ETC Labs): create an account, sign in to an existing one, get back in with a
// recovery code, and the new account's recovery codes. They wear the onboarding's own look (the wordmark, the green
// pill fields and button on the dark page) and hold no account logic: the wizard hands them EtcAccountViewModel's calls.

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.account.UsernameAvailability
import com.mochyy.mochymusic.etc.account.UsernameRules
import com.mochyy.mochymusic.etc.account.rememberUsernameAvailability
import com.mochyy.mochymusic.etc.account.usernameStatusText
import com.mochyy.mochymusic.etc.account.usernameUnusable
import com.mochyy.mochymusic.ui.screens.setup.GreenButton
import com.mochyy.mochymusic.ui.screens.setup.ReplayGreen
import com.mochyy.mochymusic.ui.screens.setup.StepDots

private val ErrorRed = Color(0xFFFF8A80)

// ---- create an account ----

/**
 * A new account: the username (its rules checked as it's typed, then whether REPLAY Cloud has it: free, an account's,
 * or reserved), the password twice. A name an account already has offers signing in instead, since it may be theirs.
 */
@Composable
internal fun CreateAccountPage(
    busy: Boolean,
    error: String?,
    onCreate: (username: String, password: String) -> Unit,
    onSignInInstead: (username: String) -> Unit,
    onBack: () -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    val problem = UsernameRules.check(username)
    val availability = rememberUsernameAvailability(if (problem == null) username else "")
    val unusable = usernameUnusable(problem, availability)
    val mismatch = confirm.isNotEmpty() && confirm != password
    val ready = !unusable && availability != UsernameAvailability.Checking && passwordProblem(password) == null && confirm == password

    AccountPageFrame(
        dot = 2,
        icon = R.drawable.person,
        title = stringResource(R.string.etc_onb_create_title),
        subtitle = stringResource(R.string.etc_onb_create_subtitle),
        onBack = onBack,
        footer = {
            GreenButton(
                text = stringResource(if (busy) R.string.etc_onb_creating else R.string.etc_acc_create),
                enabled = ready && !busy,
                onClick = { onCreate(username.trim(), password) },
            )
            Spacer(Modifier.height(6.dp))
            TextLink(stringResource(R.string.etc_onb_have_account)) { onSignInInstead("") }
        },
    ) {
        PillField(
            value = username,
            onValueChange = { username = it.take(UsernameRules.MaxLength + 4) },
            hint = stringResource(R.string.etc_onb_username_hint),
            icon = R.drawable.person,
            error = username.isNotEmpty() && unusable,
            keyboardType = KeyboardType.Ascii,
        )
        Note(
            if (availability == UsernameAvailability.NotChecked && problem == null && username.isNotEmpty()) stringResource(R.string.etc_username_rules)
            else usernameStatusText(username, problem, availability),
            isProblem = username.isNotEmpty() && unusable,
        )
        if (problem == null && availability == UsernameAvailability.Taken) {
            TextLink(stringResource(R.string.etc_acc_sign_in_instead), start = true) { onSignInInstead(username.trim()) }
        }
        Spacer(Modifier.height(14.dp))
        PasswordField(password, { password = it.take(128) }, stringResource(R.string.etc_onb_password_hint), shown, { shown = !shown }, error = password.isNotEmpty() && passwordProblem(password) != null)
        PasswordNote(password)
        Spacer(Modifier.height(14.dp))
        PasswordField(confirm, { confirm = it.take(128) }, stringResource(R.string.etc_onb_password_again_hint), shown, { shown = !shown }, error = mismatch)
        if (mismatch) Note(stringResource(R.string.etc_onb_password_mismatch), isProblem = true)
        ErrorBox(error)
    }
}

// ---- sign in ----

/**
 * An existing account: username and password, sent to REPLAY Cloud's sign-in. It never creates an account, and a
 * failure says why (wrong details, too many tries, no connection) and changes nothing on the phone.
 */
@Composable
internal fun SignInPage(
    initialUsername: String,
    busy: Boolean,
    error: String?,
    onSignIn: (username: String, password: String) -> Unit,
    onForgot: (username: String) -> Unit,
    onCreate: () -> Unit,
    onBack: () -> Unit,
) {
    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    val ready = username.isNotBlank() && password.isNotEmpty()

    AccountPageFrame(
        dot = 2,
        icon = R.drawable.login,
        title = stringResource(R.string.etc_onb_signin_title),
        subtitle = stringResource(R.string.etc_onb_signin_subtitle),
        onBack = onBack,
        footer = {
            GreenButton(
                text = stringResource(if (busy) R.string.etc_onb_signing_in else R.string.etc_acc_sign_in),
                enabled = ready && !busy,
                onClick = { onSignIn(username.trim(), password) },
            )
            Spacer(Modifier.height(6.dp))
            TextLink(stringResource(R.string.etc_onb_no_account), onClick = onCreate)
        },
    ) {
        PillField(
            value = username,
            onValueChange = { username = it.take(UsernameRules.MaxLength + 4) },
            hint = stringResource(R.string.etc_onb_username_hint),
            icon = R.drawable.person,
            keyboardType = KeyboardType.Ascii,
        )
        Spacer(Modifier.height(14.dp))
        PasswordField(password, { password = it.take(128) }, stringResource(R.string.etc_onb_password_hint), shown, { shown = !shown })
        TextLink(stringResource(R.string.etc_acc_forgot), start = true) { onForgot(username.trim()) }
        if (busy) BusyRow()
        ErrorBox(error)
    }
}

// ---- forgot password ----

/** back in with a recovery code and a new password; every other session of the account is signed out */
@Composable
internal fun RecoverPage(
    initialUsername: String,
    busy: Boolean,
    error: String?,
    onRecover: (username: String, code: String, newPassword: String) -> Unit,
    onBack: () -> Unit,
) {
    var username by remember { mutableStateOf(initialUsername) }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    val mismatch = confirm.isNotEmpty() && confirm != password
    val ready = username.isNotBlank() && code.length >= 12 && passwordProblem(password) == null && confirm == password

    AccountPageFrame(
        dot = 2,
        icon = R.drawable.key,
        title = stringResource(R.string.etc_acc_recover_title),
        subtitle = stringResource(R.string.etc_onb_recover_subtitle),
        onBack = onBack,
        footer = {
            GreenButton(
                text = stringResource(if (busy) R.string.etc_onb_recovering else R.string.etc_acc_recover_button),
                enabled = ready && !busy,
                onClick = { onRecover(username.trim(), code.trim(), password) },
            )
            Spacer(Modifier.height(6.dp))
            TextLink(stringResource(R.string.etc_onb_back_sign_in), onClick = onBack)
        },
    ) {
        PillField(username, { username = it.take(UsernameRules.MaxLength + 4) }, stringResource(R.string.etc_onb_username_hint), R.drawable.person, keyboardType = KeyboardType.Ascii)
        Spacer(Modifier.height(14.dp))
        PillField(code, { code = it.uppercase().take(16) }, stringResource(R.string.etc_acc_recovery_code), R.drawable.key, keyboardType = KeyboardType.Ascii)
        Spacer(Modifier.height(14.dp))
        PasswordField(password, { password = it.take(128) }, stringResource(R.string.etc_acc_new_password), shown, { shown = !shown }, error = password.isNotEmpty() && passwordProblem(password) != null)
        PasswordNote(password)
        Spacer(Modifier.height(14.dp))
        PasswordField(confirm, { confirm = it.take(128) }, stringResource(R.string.etc_onb_password_again_hint), shown, { shown = !shown }, error = mismatch)
        if (mismatch) Note(stringResource(R.string.etc_onb_password_mismatch), isProblem = true)
        ErrorBox(error)
    }
}

// ---- the new account's recovery codes ----

/** shown once, right after the account is made: REPLAY Cloud keeps only their hashes, so this is the only chance */
@Composable
internal fun RecoveryCodesPage(codes: List<String>, onSaved: () -> Unit) {
    val context = LocalContext.current
    val copied = stringResource(R.string.etc_acc_codes_copied)
    AccountPageFrame(
        dot = 2,
        icon = R.drawable.key,
        title = stringResource(R.string.etc_acc_codes_title),
        subtitle = stringResource(R.string.etc_acc_codes_body),
        onBack = null,
        footer = { GreenButton(text = stringResource(R.string.etc_acc_codes_saved), onClick = onSaved) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .background(ReplayGreen.copy(alpha = 0.05f))
                .border(1.5.dp, ReplayGreen.copy(alpha = 0.45f), androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .padding(vertical = 18.dp),
        ) {
            codes.forEach { Text(it, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 19.sp, letterSpacing = 1.sp) }
        }
        Spacer(Modifier.height(12.dp))
        TextLink(stringResource(R.string.etc_acc_copy)) {
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("REPLAY recovery codes", codes.joinToString("\n")))
            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
        }
    }
}

// ---- the pieces ----

/** REPLAY Cloud's password rules (supabase/functions/_shared/account.ts), checked as it's typed: 8 to 128 characters, no
 * space at either end (one typed by accident there would make it impossible to type back). Nothing else is imposed. */
private enum class PasswordProblem { TooShort, EdgeSpaces }

private fun passwordProblem(password: String): PasswordProblem? = when {
    password.length < 8 -> PasswordProblem.TooShort
    password != password.trim() -> PasswordProblem.EdgeSpaces
    else -> null
}

// the rule under a new password, red once it's broken; the password itself is never shown in a message
@Composable
private fun PasswordNote(password: String) {
    when (passwordProblem(password)) {
        PasswordProblem.EdgeSpaces -> Note(stringResource(R.string.etc_onb_password_spaces), isProblem = true)
        PasswordProblem.TooShort -> Note(stringResource(R.string.etc_acc_password_rule), isProblem = password.isNotEmpty())
        null -> Note(stringResource(R.string.etc_acc_password_rule))
    }
}

// the dark page every account step sits on: back arrow, progress, wordmark, an icon tile, the title, the fields, the button
@Composable
private fun AccountPageFrame(
    dot: Int,
    icon: Int,
    title: String,
    subtitle: String,
    onBack: (() -> Unit)?,
    footer: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF050807))) {
        val side = rememberSidePadding(maxWidth)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = Onb.MaxContentWidth)
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = side)
                .padding(top = Onb.TopClearance),
        ) {
            Box(Modifier.fillMaxWidth()) {
                if (onBack != null) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back_button_desc),
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .clickable(onClick = onBack)
                            .padding(8.dp)
                            .size(22.dp),
                    )
                }
                StepDots(current = dot, count = 4, modifier = Modifier.align(Alignment.Center))
            }
            Spacer(Modifier.height(12.dp))
            com.mochyy.mochymusic.etc.player.ReplayWordmark(Modifier.height(22.dp), lit = ReplayGreen)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(26.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .background(ReplayGreen.copy(alpha = 0.08f))
                        .border(1.5.dp, ReplayGreen.copy(alpha = 0.8f), androidx.compose.foundation.shape.RoundedCornerShape(18.dp)),
                ) {
                    Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(18.dp))
                Text(title, color = Color.White, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(subtitle, color = Onb.Subtitle, fontSize = 16.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(26.dp))
                content()
                Spacer(Modifier.height(20.dp))
            }
            footer()
            Spacer(Modifier.height(14.dp))
        }
    }
}

// a green pill like the profile page's username field, with an icon and a hint
@Composable
private fun PillField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    icon: Int,
    error: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    hidden: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val edge by animateColorAsState(
        when {
            error -> ErrorRed
            focused -> ReplayGreen
            else -> ReplayGreen.copy(alpha = 0.45f)
        },
        label = "pillEdge",
    )
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(shape)
            .background(ReplayGreen.copy(alpha = 0.05f))
            .border(1.5.dp, edge, shape)
            .padding(start = 18.dp, end = if (trailing != null) 6.dp else 18.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = ReplayGreen, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Spacer(Modifier.size(width = 1.5.dp, height = 24.dp).background(ReplayGreen.copy(alpha = 0.6f)))
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
            cursorBrush = SolidColor(ReplayGreen),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboardType, imeAction = ImeAction.Next),
            modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(hint, color = Onb.Subtitle.copy(alpha = 0.6f), fontSize = 18.sp)
                    inner()
                }
            },
        )
        trailing?.invoke()
    }
}

// a password pill with Show / Hide
@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, hint: String, shown: Boolean, onToggle: () -> Unit, error: Boolean = false) {
    PillField(
        value = value,
        onValueChange = onValueChange,
        hint = hint,
        icon = R.drawable.lock,
        error = error,
        keyboardType = KeyboardType.Password,
        hidden = !shown,
        trailing = {
            Text(
                stringResource(if (shown) R.string.etc_acc_hide else R.string.etc_acc_show),
                color = ReplayGreen,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .clickable(onClick = onToggle)
                    .semantics { role = Role.Button }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        },
    )
}

@Composable
private fun Note(text: String, isProblem: Boolean = false) {
    Text(
        text,
        color = if (isProblem) ErrorRed else Onb.Subtitle,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp),
    )
}

@Composable
private fun TextLink(text: String, start: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (start) Alignment.CenterStart else Alignment.Center) {
        Text(
            text,
            color = ReplayGreen,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                .clickable(onClick = onClick)
                .semantics { role = Role.Button }
                .padding(horizontal = 6.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun BusyRow() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        CircularProgressIndicator(color = ReplayGreen, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
    }
}

// why the last try didn't work, in REPLAY Cloud's plain words
@Composable
private fun ErrorBox(error: String?) {
    if (error.isNullOrBlank()) return
    Spacer(Modifier.height(14.dp))
    Text(
        error,
        color = ErrorRed,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(ErrorRed.copy(alpha = 0.08f))
            .border(1.dp, ErrorRed.copy(alpha = 0.4f), androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

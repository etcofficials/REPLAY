// ReplayWelcomePage.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.player.ReplayWordmark
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButton
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButtonStyle
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbCard
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnboardingPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The first page after the terms: REPLAY's logo and wordmark, a welcome, and the choice between a REPLAY Account
 * (Google sign-in through Supabase, in the browser, so REPLAY never sees a password) and carrying on as a guest, with
 * everything working either way. Signing in here offers REPLAY Cloud the same careful way the account page does: it
 * looks at the cloud first and asks before anything is backed up or merged, and never replaces what's on the phone.
 */
@Composable
fun ReplayWelcomePage(onDone: () -> Unit, viewModel: EtcAccountViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by viewModel.session.collectAsState()
    val signIn by viewModel.signIn.collectAsState()
    val prompt by viewModel.prompt.collectAsState()
    val syncOn by viewModel.syncOn.collectAsState()
    val configured = viewModel.isConfigured

    LaunchedEffect(session?.userId) {
        if (session != null) {
            viewModel.refreshProfile()
            if (!syncOn) viewModel.offerSync()
        }
    }
    LaunchedEffect(signIn) {
        (signIn as? EtcSignIn.Failed)?.let {
            Toast.makeText(context, it.message, Toast.LENGTH_LONG).show()
            viewModel.dismissProblem()
        }
    }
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

    val current = session
    OnboardingPage(
        badge = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_mochy_mark), contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
                ReplayWordmark(Modifier.padding(top = 14.dp).height(18.dp))
                Text(
                    stringResource(R.string.etc_by_etc_labs),
                    color = Onb.Subtitle,
                    fontSize = 10.sp,
                    letterSpacing = 3.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
        title = stringResource(R.string.etc_welcome_title),
        subtitle = stringResource(R.string.etc_welcome_subtitle),
        footer = {
            if (current != null) {
                OnbButton(stringResource(R.string.etc_welcome_continue), onClick = onDone, modifier = Modifier.fillMaxWidth())
            } else if (!configured) {
                // no REPLAY Cloud project in this build: no Google button that can't work, guest is the way on
                OnbButton(stringResource(R.string.etc_welcome_guest), onClick = onDone, modifier = Modifier.fillMaxWidth())
            } else {
                OnbButton(
                    stringResource(
                        when (signIn) {
                            EtcSignIn.InBrowser, EtcSignIn.Finishing -> R.string.etc_welcome_waiting
                            else -> R.string.etc_welcome_google
                        },
                    ),
                    onClick = ::openSignIn,
                    enabled = signIn == EtcSignIn.Idle || signIn is EtcSignIn.Failed,
                    modifier = Modifier.fillMaxWidth(),
                )
                OnbButton(
                    stringResource(R.string.etc_welcome_guest),
                    onClick = onDone,
                    style = OnbButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OnbCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.etc_welcome_cloud_title), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.etc_welcome_cloud_body), color = Onb.Subtitle, fontSize = 12.sp, lineHeight = 17.sp)
                    Text(stringResource(R.string.etc_welcome_guest_body), color = Onb.Subtitle, fontSize = 12.sp, lineHeight = 17.sp)
                    if (!configured) {
                        Text(stringResource(R.string.etc_google_unavailable_short), color = Color.White, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    if (current != null) {
                        Text(
                            stringResource(R.string.etc_welcome_signed_in, current.name ?: current.email ?: ""),
                            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
    prompt?.let { asked -> PromptDialog(asked, viewModel) }
}

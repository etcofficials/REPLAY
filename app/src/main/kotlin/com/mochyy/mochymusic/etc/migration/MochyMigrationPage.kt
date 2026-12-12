// MochyMigrationPage.kt
// ETC Labs addition. ETC Music is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.migration

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButton
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButtonStyle
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbCard
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbError
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnboardingPage

/** Mochy's app ids: 10.0.0 on, its debug build, and 8.x's; the manifest's <queries> lets ETC Music see whether one is installed */
private val MochyPackages = listOf("com.mochy.mochymusic", "com.mochy.mochymusic.debug", "com.mochyy.mochymusic")

/** the launch intent of an installed Mochy, or null; Android's app sandbox means ETC Music can only open it, never read its data */
fun mochyLaunchIntent(context: Context): Intent? =
    MochyPackages.firstNotNullOfOrNull { runCatching { context.packageManager.getLaunchIntentForPackage(it) }.getOrNull() }

/**
 * The first page after the terms: a Mochy user can bring their library over from a Mochy export, or carry on.
 * The import itself is Mochy's own transfer import (importer/transfer), which checks the file and restarts to finish.
 */
@Composable
fun MochyMigrationPage(error: String?, onImport: () -> Unit, onSkip: () -> Unit) {
    val context = LocalContext.current
    val mochy = remember { mochyLaunchIntent(context) }
    OnboardingPage(
        badge = {
            Icon(painterResource(R.drawable.ic_mochy_mark), contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
        },
        title = stringResource(R.string.etc_migrate_title),
        subtitle = stringResource(R.string.etc_migrate_subtitle),
        footer = {
            OnbButton(stringResource(R.string.etc_migrate_import), onClick = onImport, modifier = Modifier.fillMaxWidth())
            OnbButton(
                stringResource(R.string.etc_migrate_skip),
                onClick = onSkip,
                style = OnbButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OnbCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(if (mochy != null) R.string.etc_migrate_found else R.string.etc_migrate_how),
                        color = Color.White, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(stringResource(R.string.etc_migrate_brings), color = Onb.Subtitle, fontSize = 12.sp, lineHeight = 17.sp)
                    Text(stringResource(R.string.etc_migrate_safe), color = Onb.Subtitle, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
            if (mochy != null) {
                OnbButton(
                    stringResource(R.string.etc_migrate_open_mochy),
                    onClick = { runCatching { context.startActivity(mochy.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                    style = OnbButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (error != null) {
                Text(error, color = OnbError, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

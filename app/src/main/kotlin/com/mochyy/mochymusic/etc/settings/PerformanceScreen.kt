// PerformanceScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.etc.EtcWaveformMotionKey
import com.mochyy.mochymusic.etc.sync.EtcCloudSyncWorker
import com.mochyy.mochymusic.ui.component.SettingsGroup
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationPageSubtitle
import com.mochyy.mochymusic.utils.rememberPreference

const val PerformanceRoute = "etc_performance"

/**
 * Settings, Performance & Battery: a few plain choices about what REPLAY does in the background. Every default is
 * the full REPLAY experience; nothing here turns the look down.
 */
@Composable
fun PerformanceScreen(navController: NavController) {
    val context = LocalContext.current
    var motion by rememberPreference(EtcWaveformMotionKey, true)
    var syncHours by remember { mutableIntStateOf(EtcCloudSyncWorker.intervalHours(context)) }

    SubSettingsScaffold(title = stringResource(R.string.etc_performance), onBack = { navController.navigateUp() }) {
        IntegrationPageSubtitle(stringResource(R.string.etc_performance_subtitle))
        SettingsGroup(
            title = stringResource(R.string.etc_performance_visuals),
            items = listOf(
                SettingsItem(
                    icon = painterResource(R.drawable.equalizer),
                    title = { Text(stringResource(R.string.etc_performance_waveform)) },
                    descriptionText = stringResource(R.string.etc_performance_waveform_desc),
                    trailingContent = { Switch(checked = motion, onCheckedChange = { motion = it }) },
                    onClick = { motion = !motion },
                ),
            ),
        )
        Spacer(Modifier.height(12.dp))
        SettingsGroup(
            title = stringResource(R.string.etc_performance_background),
            items = listOf(
                SettingsItem(
                    icon = painterResource(R.drawable.cloud),
                    title = { Text(stringResource(R.string.etc_performance_sync)) },
                    descriptionText = stringResource(
                        when (syncHours) {
                            24 -> R.string.etc_performance_sync_daily
                            0 -> R.string.etc_performance_sync_open
                            else -> R.string.etc_performance_sync_6h
                        },
                    ),
                    onClick = {
                        val choices = EtcCloudSyncWorker.IntervalChoices
                        val next = choices[(choices.indexOf(syncHours) + 1) % choices.size]
                        syncHours = next
                        EtcCloudSyncWorker.setIntervalHours(context, next)
                    },
                ),
                SettingsItem(
                    icon = painterResource(R.drawable.integration),
                    title = { Text(stringResource(R.string.etc_performance_discord)) },
                    descriptionText = stringResource(R.string.etc_performance_discord_desc),
                    onClick = { navController.navigate(com.mochyy.mochymusic.ui.screens.settings.integrations.discord.DiscordRoute) },
                ),
                SettingsItem(
                    icon = painterResource(R.drawable.storage),
                    title = { Text(stringResource(R.string.etc_performance_cache)) },
                    descriptionText = stringResource(R.string.etc_performance_cache_desc),
                    onClick = { navController.navigate("storage_settings") },
                ),
            ),
        )
        Spacer(Modifier.height(32.dp))
    }
}

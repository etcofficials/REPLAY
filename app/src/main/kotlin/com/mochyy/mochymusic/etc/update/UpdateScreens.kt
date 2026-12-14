// UpdateScreens.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.update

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.core.updater.canInstallPackages
import com.mochyy.mochymusic.core.updater.formatBytes
import com.mochyy.mochymusic.core.updater.installApk
import com.mochyy.mochymusic.core.updater.requestInstallPermission
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

const val UpdateRoute = "etc_update"

fun updateProblemText(reason: String): Int = when (reason) {
    "offline" -> R.string.etc_update_err_offline
    "metadata" -> R.string.etc_update_err_metadata
    "storage" -> R.string.etc_update_err_storage
    "checksum" -> R.string.etc_update_err_checksum
    "signature", "untrusted" -> R.string.etc_update_err_signature
    "version" -> R.string.etc_update_err_version
    else -> R.string.etc_update_err_interrupted
}

/** Settings → About REPLAY → Check for updates: what's new, the download, and the hand-off to Android's installer */
@Composable
fun UpdateScreen(navController: NavController) {
    val context = LocalContext.current
    val app = context.applicationContext
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val scope = rememberCoroutineScope()
    val state by ReplayUpdates.state.collectAsState()
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var beta by remember { mutableStateOf(ReplayUpdates.betaChannel(app)) }
    LaunchedEffect(Unit) { if (state is ReplayUpdates.State.Idle || state is ReplayUpdates.State.UpToDate) ReplayUpdates.check(app, force = true) }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

    Column(Modifier.fillMaxSize().background(theme.background)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 12.dp, end = 20.dp, bottom = 8.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { navController.navigateUp() }) {
                androidx.compose.foundation.Image(painterResource(R.drawable.arrow_back), stringResource(R.string.back_button_desc), colorFilter = ColorFilter.tint(theme.ink), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.etc_update_title), color = theme.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottom + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Text(stringResource(R.string.etc_update_installed, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE), color = theme.inkSoft, fontSize = 14.sp) }
            val release = when (val s = state) {
                is ReplayUpdates.State.Available -> s.release
                is ReplayUpdates.State.Downloading -> s.release
                is ReplayUpdates.State.ReadyToInstall -> s.release
                is ReplayUpdates.State.Failed -> s.release
                else -> null
            }
            when (val s = state) {
                ReplayUpdates.State.Checking, ReplayUpdates.State.Idle -> item { Card { Text(stringResource(R.string.etc_update_checking), color = theme.ink) } }
                ReplayUpdates.State.UpToDate -> item { Card { Text(stringResource(R.string.etc_update_up_to_date), color = theme.ink) } }
                is ReplayUpdates.State.Failed -> if (release == null) item {
                    Card {
                        Text(stringResource(updateProblemText(s.reason)), color = theme.ink)
                        Spacer(Modifier.height(10.dp))
                        Pill(stringResource(R.string.etc_home_retry), { scope.launch { ReplayUpdates.check(app, force = true) } })
                    }
                }
                else -> Unit
            }
            if (release != null) {
                item {
                    Card {
                        Text(release.title, color = theme.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.etc_update_version_line, release.versionName, release.versionCode, formatBytes(release.apkSize)), color = theme.inkSoft, fontSize = 13.sp)
                        if (release.channel != "stable") Text(stringResource(R.string.etc_update_beta_badge), color = theme.accent, fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                        Text(release.notes.ifBlank { stringResource(R.string.etc_update_no_notes) }, color = theme.ink, fontSize = 14.sp)
                    }
                }
                item {
                    when (val s = state) {
                        is ReplayUpdates.State.Downloading -> Card {
                            Text(stringResource(R.string.etc_update_downloading, (s.progress * 100).toInt()), color = theme.ink)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth(), color = theme.accent)
                            Spacer(Modifier.height(10.dp))
                            Pill(stringResource(R.string.etc_update_cancel), { downloadJob?.cancel() }, primary = false)
                        }
                        is ReplayUpdates.State.ReadyToInstall -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.etc_update_verified), color = theme.inkSoft, fontSize = 13.sp)
                            Pill(stringResource(R.string.etc_update_install), {
                                if (!canInstallPackages(context)) requestInstallPermission(context) else installApk(context, s.apk)
                            }, modifier = Modifier.fillMaxWidth())
                            Text(stringResource(R.string.etc_update_install_note), color = theme.inkSoft, fontSize = 13.sp)
                            Pill(stringResource(R.string.etc_update_remove), { ReplayUpdates.discard(app, s.release); scope.launch { ReplayUpdates.check(app, force = true) } }, modifier = Modifier.fillMaxWidth(), primary = false)
                        }
                        is ReplayUpdates.State.Failed -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(updateProblemText(s.reason)), color = theme.ink)
                            Pill(stringResource(R.string.etc_home_retry), { downloadJob = scope.launch { ReplayUpdates.download(app, release) } }, modifier = Modifier.fillMaxWidth())
                        }
                        else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Pill(stringResource(R.string.etc_update_now), { downloadJob = scope.launch { ReplayUpdates.download(app, release) } }, modifier = Modifier.fillMaxWidth())
                            Pill(stringResource(R.string.etc_update_later), { ReplayUpdates.snooze(app, release); navController.navigateUp() }, modifier = Modifier.fillMaxWidth(), primary = false)
                        }
                    }
                }
            }
            item {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { beta = !beta; ReplayUpdates.setBetaChannel(app, beta) }) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.etc_update_beta), color = theme.ink, fontSize = 15.sp)
                            Text(stringResource(R.string.etc_update_beta_sub), color = theme.inkSoft, fontSize = 12.sp)
                        }
                        Switch(checked = beta, onCheckedChange = { beta = it; ReplayUpdates.setBetaChannel(app, it); scope.launch { ReplayUpdates.check(app, force = true) } })
                    }
                    Spacer(Modifier.height(8.dp))
                    Pill(stringResource(R.string.etc_update_check), { scope.launch { ReplayUpdates.check(app, force = true) } }, primary = false)
                }
            }
        }
    }
}

/** the subtle mark on Home while an update waits (not while the person asked to be reminded later) */
@Composable
fun UpdateAvailableCard(onOpen: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    val state by ReplayUpdates.state.collectAsState()
    val updatedText = stringResource(R.string.etc_update_done, BuildConfig.VERSION_NAME)
    LaunchedEffect(Unit) {
        // once after an update: say so (and the installer file is tidied away)
        if (ReplayUpdates.justUpdatedTo(app) != null) android.widget.Toast.makeText(app, updatedText, android.widget.Toast.LENGTH_LONG).show()
        ReplayUpdates.check(app, force = false)
    }
    val release = when (val s = state) {
        is ReplayUpdates.State.Available -> s.release
        is ReplayUpdates.State.ReadyToInstall -> s.release
        else -> null
    } ?: return
    if (ReplayUpdates.isSnoozed(app, release)) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(theme.card).clickable(onClick = onOpen).padding(14.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(theme.accent))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.etc_update_available, release.versionName), color = theme.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.etc_update_see_new), color = theme.inkSoft, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(theme.card).padding(18.dp)) { content() }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true) {
    val theme = com.mochyy.mochymusic.etc.theme.LocalReplayTheme.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(46.dp).clip(RoundedCornerShape(50))
            .background(if (primary) theme.accent else Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick).padding(horizontal = 18.dp),
    ) { Text(text, color = if (primary) Color(0xFF14101A) else theme.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

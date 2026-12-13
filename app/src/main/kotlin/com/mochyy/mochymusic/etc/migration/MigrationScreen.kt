// MigrationScreen.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.migration

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.importer.transfer.TransferExporter
import com.mochyy.mochymusic.importer.transfer.TransferImporter
import com.mochyy.mochymusic.importer.transfer.TransferManifest
import com.mochyy.mochymusic.importer.transfer.TransferRestore
import com.mochyy.mochymusic.ui.component.SettingsGroup
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.integrations.IntegrationPageSubtitle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** Settings, Import & Migration */
const val MigrationRoute = "etc_migration"

/** where the import is */
sealed interface MigrationState {
    data object Idle : MigrationState
    data object Checking : MigrationState
    /** a valid export picked, waiting for the person to choose merge or replace */
    data class Ready(val source: Uri, val manifest: TransferManifest) : MigrationState
    data class Working(val stage: Int, val progress: Float?) : MigrationState
    data class Merged(val result: MergeResult) : MigrationState
    data class Failed(val message: String) : MigrationState
}

@HiltViewModel
class MigrationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importer: TransferImporter,
    private val exporter: TransferExporter,
    private val database: MusicDatabase,
) : ViewModel() {
    private val _state = MutableStateFlow<MigrationState>(MigrationState.Idle)
    val state: StateFlow<MigrationState> = _state.asStateFlow()

    /** the copy of the library made before the last replace, if there is one */
    val safetyBackup: File? get() = safetyFile(context).takeIf { it.exists() && it.length() > 0 }

    fun check(source: Uri) {
        _state.value = MigrationState.Checking
        viewModelScope.launch {
            importer.peek(source)
                .onSuccess { _state.value = MigrationState.Ready(source, it) }
                .onFailure { _state.value = MigrationState.Failed(it.message ?: context.getString(R.string.etc_mig_not_export)) }
        }
    }

    /** adds the export to the library here; nothing on the phone is replaced */
    fun merge(source: Uri) {
        _state.value = MigrationState.Working(R.string.etc_mig_merging, null)
        viewModelScope.launch {
            LibraryMerge.merge(context, database, source)
                .onSuccess { _state.value = MigrationState.Merged(it) }
                .onFailure { _state.value = MigrationState.Failed(it.message ?: context.getString(R.string.etc_mig_failed)) }
        }
    }

    /** makes a safety copy of the library here, then replaces it with the export (Mochy's own full import, settings included) */
    fun replace(source: Uri) {
        _state.value = MigrationState.Working(R.string.etc_mig_backing_up, null)
        viewModelScope.launch {
            val backup = safetyFile(context)
            backup.parentFile?.mkdirs()
            val saved = exporter.exportBackup(backup) { _state.value = MigrationState.Working(R.string.etc_mig_backing_up, it) }
            if (saved.isFailure) {
                // without the safety copy nothing is replaced
                _state.value = MigrationState.Failed(context.getString(R.string.etc_mig_backup_failed))
                return@launch
            }
            stage(source)
        }
    }

    /** puts back the library saved before the last replace */
    fun restoreSafetyBackup() {
        val file = safetyBackup ?: return
        viewModelScope.launch { stage(Uri.fromFile(file)) }
    }

    private suspend fun stage(source: Uri) {
        _state.value = MigrationState.Working(R.string.etc_mig_importing, 0f)
        importer.stage(source) { _state.value = MigrationState.Working(R.string.etc_mig_importing, it) }
            .onSuccess {
                delay(1_200)
                TransferRestore.restartToFinish(context)
            }
            .onFailure { _state.value = MigrationState.Failed(it.message ?: context.getString(R.string.etc_mig_failed)) }
    }

    /** a merge writes straight into the library; restarting lets every screen read it afresh */
    fun restartAfterMerge() = TransferRestore.restartToFinish(context)

    fun dismiss() {
        if (_state.value !is MigrationState.Working) _state.value = MigrationState.Idle
    }

    private companion object {
        fun safetyFile(context: Context) = File(context.filesDir, "replay-safety/library-before-replace.zip")
    }
}

/**
 * Settings, Import & Migration: bring a Mochy (or REPLAY) library over whenever the person wants, never during setup.
 * The export is checked first and its contents shown; then it's either added to the library here (the default: nothing
 * replaced, duplicates skipped) or, only when asked for, put in place of it after a safety copy is made.
 */
@Composable
fun MigrationScreen(navController: NavController, viewModel: MigrationViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    var confirmReplace by remember { mutableStateOf<Uri?>(null) }
    val mochy = remember { mochyLaunchIntent(context) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.check(uri)
    }

    SubSettingsScaffold(title = stringResource(R.string.etc_mig_title), onBack = { navController.navigateUp() }) {
        IntegrationPageSubtitle(stringResource(R.string.etc_mig_subtitle))
        SettingsGroup(
            title = stringResource(R.string.etc_mig_from_mochy),
            items = listOfNotNull(
                SettingsItem(
                    icon = painterResource(R.drawable.info),
                    title = { Text(stringResource(R.string.etc_mig_how_title)) },
                    descriptionText = stringResource(R.string.etc_migrate_how),
                ),
                if (mochy != null) SettingsItem(
                    icon = painterResource(R.drawable.ic_mochy_mark),
                    title = { Text(stringResource(R.string.etc_migrate_open_mochy)) },
                    onClick = { runCatching { context.startActivity(mochy.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                ) else null,
                SettingsItem(
                    icon = painterResource(R.drawable.restore),
                    title = { Text(stringResource(R.string.etc_migrate_import)) },
                    descriptionText = stringResource(R.string.etc_mig_pick_desc),
                    enabled = state !is MigrationState.Working,
                    onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                ),
            ),
        )

        when (val s = state) {
            MigrationState.Checking -> StatusLine(stringResource(R.string.etc_mig_checking), null)
            is MigrationState.Working -> StatusLine(stringResource(s.stage), s.progress)
            is MigrationState.Failed -> StatusLine(s.message, null, error = true)
            else -> Unit
        }

        Spacer(Modifier.height(12.dp))
        SettingsGroup(
            title = stringResource(R.string.etc_mig_brings_title),
            items = listOf(
                SettingsItem(title = { Text(stringResource(R.string.etc_mig_brings)) }),
                SettingsItem(title = { Text(stringResource(R.string.etc_mig_not_brought)) }),
            ),
        )

        viewModel.safetyBackup?.let {
            Spacer(Modifier.height(12.dp))
            SettingsGroup(
                items = listOf(
                    SettingsItem(
                        icon = painterResource(R.drawable.history),
                        title = { Text(stringResource(R.string.etc_mig_undo)) },
                        descriptionText = stringResource(R.string.etc_mig_undo_desc),
                        enabled = state !is MigrationState.Working,
                        onClick = viewModel::restoreSafetyBackup,
                    ),
                ),
            )
        }
        Spacer(Modifier.height(32.dp))
    }

    when (val s = state) {
        is MigrationState.Ready -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            title = { Text(stringResource(R.string.etc_mig_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val from = MigrationReport.appName(s.manifest.appId)
                    Text(stringResource(R.string.etc_mig_preview_from, from, s.manifest.appVersion))
                    Text(stringResource(R.string.etc_mig_preview_counts, s.manifest.songs, s.manifest.playlists, s.manifest.plays))
                    Text(stringResource(R.string.etc_mig_preview_choice), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.merge(s.source) }) { Text(stringResource(R.string.etc_mig_merge)) } },
            dismissButton = {
                TextButton(onClick = { confirmReplace = s.source; viewModel.dismiss() }) {
                    Text(stringResource(R.string.etc_mig_replace), color = MaterialTheme.colorScheme.error)
                }
            },
        )
        is MigrationState.Merged -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.etc_mig_merged_title)) },
            text = {
                val r = s.result
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.etc_mig_merged_body, r.songs, r.likes, r.playlists, r.playlistSongs, r.albums, r.artists, r.plays))
                    if (r.skipped.isNotEmpty()) {
                        Text(stringResource(R.string.etc_mig_merged_skipped, r.skipped.joinToString(", ")), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::restartAfterMerge) { Text(stringResource(R.string.etc_mig_restart)) } },
        )
        else -> Unit
    }

    confirmReplace?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmReplace = null },
            title = { Text(stringResource(R.string.etc_mig_replace_title)) },
            text = { Text(stringResource(R.string.etc_mig_replace_body)) },
            confirmButton = {
                TextButton(onClick = { confirmReplace = null; viewModel.replace(uri) }) {
                    Text(stringResource(R.string.etc_mig_replace_yes), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = null }) { Text(stringResource(R.string.etc_cancel)) } },
        )
    }
}

@Composable
private fun StatusLine(text: String, progress: Float?, error: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if (!error) {
            if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

/** the profile page's tile into Import & Migration, in the same card style as its neighbours */
@Composable
fun MigrationTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.972f else 1f, spring(dampingRatio = 0.65f, stiffness = 620f), label = "migrationTilePress")
    Box(
        modifier = modifier
            .height(112.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF131313))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.etc_mig_tile),
            color = Color(0xFFEAEAEA),
            fontSize = 16.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

// MigrationReportDialog.kt
// ETC Labs addition. ETC Music is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R

/** The once-only report after an import: what came over, counted, and plainly what didn't. */
@Composable
fun MigrationReportDialog(report: MigrationReport, onDismiss: () -> Unit) {
    val brought = buildList {
        report.librarySongs?.let { add(stringResource(R.string.etc_migration_songs, it)) }
        report.likedSongs?.let { add(stringResource(R.string.etc_migration_liked, it)) }
        report.playlists?.let { add(stringResource(R.string.etc_migration_playlists, it, report.playlistSongs ?: 0)) }
        report.savedAlbums?.let { add(stringResource(R.string.etc_migration_albums, it)) }
        report.savedArtists?.let { add(stringResource(R.string.etc_migration_artists, it)) }
        report.plays?.let { add(stringResource(R.string.etc_migration_plays, it)) }
        add(stringResource(R.string.etc_migration_settings))
    }
    val left = buildList {
        add(stringResource(R.string.etc_migration_no_logins))
        add(stringResource(R.string.etc_migration_no_queue))
        add(stringResource(R.string.etc_migration_no_code_modules))
        if (report.downloadsNotIncluded > 0) add(stringResource(R.string.etc_migration_no_downloads, report.downloadsNotIncluded))
        if (report.missingLocalSongs > 0) add(stringResource(R.string.etc_migration_missing_local, report.missingLocalSongs))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etc_migration_report_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.etc_migration_report_from, report.fromApp, report.fromVersion), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.etc_migration_brought), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                brought.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                Text(stringResource(R.string.etc_migration_not_brought), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                left.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.etc_migration_ok)) } },
    )
}

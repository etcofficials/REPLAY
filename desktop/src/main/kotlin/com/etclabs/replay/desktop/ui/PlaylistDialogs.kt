// PlaylistDialogs.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.Playlist
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch

/** which playlist dialog is open: add a song to a playlist, a new playlist, a rename, or a delete to confirm */
object PlaylistPicker {
    var song by mutableStateOf<Song?>(null)
    var creating by mutableStateOf(false)
    var renaming by mutableStateOf<Playlist?>(null)
    var deleting by mutableStateOf<Playlist?>(null)
}

@Composable
fun PlaylistDialogs(state: AppState) {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    val playlists by Library.playlists.collectAsState()

    PlaylistPicker.song?.let { song ->
        AlertDialog(
            onDismissRequest = { PlaylistPicker.song = null },
            containerColor = t.card,
            title = { Text("Add to playlist", color = t.ink, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(Modifier.width(380.dp).heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(song.title, color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
                    if (playlists.isEmpty()) Text("No playlists yet.", color = t.inkSoft, fontSize = 14.sp)
                    playlists.forEach { p ->
                        val already = p.songs.any { it.id == song.id }
                        Text(
                            p.name + if (already) "  (already in it)" else "",
                            color = if (already) t.inkSoft else t.ink, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand).clickable(enabled = !already) {
                                PlaylistPicker.song = null
                                scope.launch { Library.savePlaylist(p.id, p.name, p.songs + song) }
                            }.padding(vertical = 8.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton({ PlaylistPicker.song = null; PlaylistPicker.creating = true; pendingSong = song }) { Text("New playlist", color = t.accent) } },
            dismissButton = { TextButton({ PlaylistPicker.song = null }) { Text("Cancel", color = t.inkSoft) } },
        )
    }

    if (PlaylistPicker.creating) NameDialog("New playlist", "", "Create", state, onDone = { name ->
        PlaylistPicker.creating = false
        val first = pendingSong
        pendingSong = null
        if (name != null) scope.launch { Library.savePlaylist(null, name, listOfNotNull(first)) }
    })

    PlaylistPicker.renaming?.let { p ->
        NameDialog("Rename playlist", p.name, "Rename", state, onDone = { name ->
            PlaylistPicker.renaming = null
            if (name != null && name != p.name) {
                state.openPlaylist = p.copy(name = name)
                scope.launch { Library.savePlaylist(p.id, name, p.songs) }
            }
        })
    }

    PlaylistPicker.deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { PlaylistPicker.deleting = null },
            containerColor = t.card,
            title = { Text("Delete \"${p.name}\"?", color = t.ink, fontWeight = FontWeight.SemiBold) },
            text = { Text("It's removed here and from REPLAY on your other devices. The songs themselves stay in your library.", color = t.inkSoft, fontSize = 14.sp) },
            confirmButton = {
                TextButton({
                    PlaylistPicker.deleting = null
                    scope.launch { Library.deletePlaylist(p.id) }
                    if (state.page == Page.PlaylistDetail) state.go(Page.Playlists)
                }) { Text("Delete", color = t.accent) }
            },
            dismissButton = { TextButton({ PlaylistPicker.deleting = null }) { Text("Cancel", color = t.inkSoft) } },
        )
    }
}

/** a song waiting to go into a playlist that's being created from the Add to playlist dialog */
private var pendingSong: Song? = null

@Composable
private fun NameDialog(title: String, initial: String, action: String, state: AppState, onDone: (String?) -> Unit) {
    val t = LocalTokens.current
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { state.typing = false; onDone(null) },
        containerColor = t.card,
        title = { Text(title, color = t.ink, fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(name, { name = it.take(100) }, singleLine = true, label = { Text("Name") },
                modifier = Modifier.width(360.dp).onFocusChanged { state.typing = it.isFocused })
        },
        confirmButton = { TextButton({ state.typing = false; onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(action, color = t.accent) } },
        dismissButton = { TextButton({ state.typing = false; onDone(null) }) { Text("Cancel", color = t.inkSoft) } },
    )
}

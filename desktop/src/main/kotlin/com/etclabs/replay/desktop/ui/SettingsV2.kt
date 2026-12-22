// SettingsV2.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch

/**
 * REPLAY 2.0 settings for Windows, from the Android settings that make sense on a PC. Every one does what it says:
 * the equalizer and "Even out volume" go through ffmpeg (the song carries on from where it is with the new sound),
 * the output picks the sound device, the sleep timer pauses the music, and pausing history stops recording plays.
 */
@Composable
fun PlaybackSettings(state: AppState) {
    val t = LocalTokens.current
    SectionTitle("Playback")
    Text("Songs play one at a time with a two-second pause between them, the same as REPLAY on Android. Crossfade isn't part of REPLAY.", color = t.inkSoft, fontSize = 12.sp)
    Spacer(Modifier.height(10.dp))
    val sleep by Player.sleepAt.collectAsState()
    Text("Sleep timer" + when (sleep) { null -> ""; -1L -> ": at the end of this song"; else -> ": pauses at " + java.time.Instant.ofEpochMilli(sleep!!).atZone(java.time.ZoneId.systemDefault()).toLocalTime().withNano(0) }, color = t.ink, fontSize = 14.sp)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15, 30, 45, 60).forEach { m -> Pill("$m min", primary = false) { Player.setSleepTimer(m) } }
        Pill("End of song", primary = false) { Player.setSleepTimer(-1) }
        if (sleep != null) Pill("Off") { Player.setSleepTimer(null) }
    }

    Text("Audio quality", color = t.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
    Text("Lower quality uses less internet; it applies from the next song", color = t.inkSoft, fontSize = 12.sp)
    var quality by remember { mutableStateOf(Settings.get("audioQuality", "high")) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
        listOf("high" to "High", "normal" to "Normal", "low" to "Data saver").forEach { (k, label) ->
            Pill(label, primary = quality == k) { quality = k; Settings.put("audioQuality", k); Player.qualityChanged() }
        }
    }

    SectionTitle("Sound")
    Toggle("Equalizer", "Five bands, applied to every song", "eqOn") { Player.soundChanged() }
    if (Settings.getBool("eqOn", false)) {
        Player.EqBands.forEachIndexed { i, f ->
            var g by remember { mutableStateOf(Settings.getFloat("eq$i", 0f)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (f >= 1000) "${f / 1000} kHz" else "$f Hz", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.width(70.dp))
                Slider(
                    value = g, onValueChange = { g = it }, valueRange = -12f..12f, steps = 23,
                    onValueChangeFinished = { Settings.put("eq$i", g.toDouble()); Player.soundChanged() },
                    colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent),
                    modifier = Modifier.width(320.dp),
                )
                Text("%+.0f dB".format(g), color = t.ink, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp))
            }
        }
        Pill("Reset to flat", primary = false) { Player.EqBands.indices.forEach { Settings.put("eq$it", 0.0) }; Player.soundChanged() }
    }
    Toggle("Even out volume", "Quiet and loud songs play at a similar level", "evenVolume") { Player.soundChanged() }
    Spacer(Modifier.height(10.dp))
    Text("Audio output", color = t.ink, fontSize = 14.sp)
    var output by remember { mutableStateOf(Settings.get("output", "System default")) }
    val outputs = remember { Player.outputs() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
        outputs.forEach { name ->
            Pill((if (name == output) "● " else "") + name, primary = name == output) { output = name; Settings.put("output", name); Player.soundChanged() }
        }
    }

    SectionTitle("Privacy")
    Toggle("Pause listening history", "While on, songs you play aren't added to your history, Recap or recommendations", "pauseHistory")

    SectionTitle("Appearance")
    Toggle("Reduce motion", "Keeps the song-coloured backgrounds still", "reduceMotion")
    Text("Song colours: Home, the mix pages and Lyrics take their colours from the playing song's artwork.", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

    SectionTitle("Windows")
    Toggle("Keep playing when the window is closed", "REPLAY stays in the system tray (by the clock): Play/Pause, Next, Open and Quit are there", "closeToTray") { DesktopPrefs.changed() }
    Toggle("Song notifications", "A Windows notification with the song's name when it changes and REPLAY isn't in front", "notifySongs") { DesktopPrefs.changed() }
    var atStart by remember { mutableStateOf(DesktopPrefs.startsWithWindows()) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Switch(atStart, onCheckedChange = { on -> DesktopPrefs.setStartsWithWindows(on); atStart = DesktopPrefs.startsWithWindows() })
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Open REPLAY when Windows starts", color = t.ink, fontSize = 14.sp)
            Text(if (DesktopPrefs.appPath == null) "Available in the installed app" else "Starts with your Windows account", color = t.inkSoft, fontSize = 12.sp)
        }
    }

    SectionTitle("Lyrics")
    var lyricsSize by remember { mutableStateOf(Settings.getFloat("lyricsSize", 1f)) }
    Text("Lyrics text size: ${(lyricsSize * 100).toInt()}%", color = t.ink, fontSize = 14.sp)
    Slider(
        value = lyricsSize, onValueChange = { lyricsSize = it }, valueRange = 0.8f..1.4f, steps = 5,
        onValueChangeFinished = { Settings.put("lyricsSize", lyricsSize.toDouble()) },
        colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent), modifier = Modifier.width(320.dp),
    )
    Text("Lyrics come from LRCLIB. Timed lyrics follow the music on the Lyrics page and in Now Playing; untimed ones are shown as text.", color = t.inkSoft, fontSize = 12.sp)

    SectionTitle("Your library")
    LibraryTransfer()

    SectionTitle("Downloads")
    val downloaded by com.etclabs.replay.desktop.data.Downloads.songs.collectAsState()
    Text("Songs you download (Download in a song's menu) are kept in ${com.etclabs.replay.desktop.data.Downloads.folder.absolutePath} and play from there without the internet. ${downloaded.size} downloaded.", color = t.inkSoft, fontSize = 13.sp)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Open the Downloads page", primary = false) { state.go(Page.Downloads) }
        Pill("Show the folder", primary = false) { runCatching { java.awt.Desktop.getDesktop().open(com.etclabs.replay.desktop.data.Downloads.folder) } }
    }
}

@Composable
internal fun Toggle(title: String, sub: String, key: String, default: Boolean = false, onChange: () -> Unit = {}) {
    val t = LocalTokens.current
    var on by remember { mutableStateOf(Settings.getBool(key, default)) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Switch(on, onCheckedChange = { on = it; Settings.put(key, it); onChange() })
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = t.ink, fontSize = 14.sp)
            Text(sub, color = t.inkSoft, fontSize = 12.sp)
        }
    }
}

/**
 * REPLAY 2.0, the same Discord options as on Android: "Listening to" or "Playing", the two buttons (both open REPLAY;
 * their labels can be changed) and what is shown. A part switched off never reaches Discord.
 */
@Composable
fun DiscordOptions() {
    val t = LocalTokens.current
    val d = com.etclabs.replay.desktop.media.DiscordPresence
    Column(Modifier.padding(start = 4.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var kind by remember { mutableStateOf(d.kind) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Listening to REPLAY", primary = kind == "listening") { kind = "listening"; Settings.put("discordKind", kind); d.optionsChanged() }
            Pill("Playing REPLAY", primary = kind == "playing") { kind = "playing"; Settings.put("discordKind", kind); d.optionsChanged() }
        }
        Text("Buttons", color = t.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        DiscordButtonField("1st button", "discordButton1", d.DefaultButton1)
        DiscordButtonField("2nd button", "discordButton2", d.DefaultButton2)
        Text("Both buttons open REPLAY. While you host Listen Together, the first one is your invitation.", color = t.inkSoft, fontSize = 12.sp)
        Text("What Discord shows", color = t.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Toggle("Song name", "The song's title (and album)", "discordShowSong", default = true) { d.optionsChanged() }
        Toggle("Artist", "Who sings it", "discordShowArtist", default = true) { d.optionsChanged() }
        Toggle("Artwork", "The song's cover, or REPLAY's logo when off", "discordShowArtwork", default = true) { d.optionsChanged() }
        Toggle("Time", "How far into the song you are", "discordShowTime", default = true) { d.optionsChanged() }
        Toggle("Buttons", "The two buttons under your status", "discordShowButtons", default = true) { d.optionsChanged() }
    }
}

@Composable
private fun DiscordButtonField(name: String, key: String, default: String) {
    val t = LocalTokens.current
    var text by remember { mutableStateOf(Settings.get(key, default)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.width(90.dp))
        androidx.compose.material3.OutlinedTextField(
            value = text, singleLine = true, modifier = Modifier.width(260.dp),
            onValueChange = { v -> text = v.take(32); Settings.put(key, text); com.etclabs.replay.desktop.media.DiscordPresence.optionsChanged() },
            textStyle = androidx.compose.ui.text.TextStyle(color = t.ink, fontSize = 14.sp),
        )
        Text("Opens: REPLAY", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

/**
 * REPLAY 2.0, from Android's "Import, export and migration": the liked songs and playlists saved to a file, and a
 * file like it brought back in. Importing only adds (songs already liked and playlists with the same name are
 * skipped); nothing in the library is removed or replaced.
 */
@Composable
private fun LibraryTransfer() {
    val t = LocalTokens.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    Text("Save your liked songs and playlists to a file, or add them from one (another PC, or a backup).", color = t.inkSoft, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Pill("Export to a file", primary = false) {
            val file = chooseFile(save = true) ?: return@Pill
            scope.launch {
                note = runCatching { com.etclabs.replay.desktop.data.LibraryFile.export(file) }.fold(
                    { "Saved ${it.first} liked songs and ${it.second} playlists to ${file.name}" }, { "Couldn't save the file: ${it.message}" })
            }
        }
        Pill("Import from a file", primary = false) {
            val file = chooseFile(save = false) ?: return@Pill
            scope.launch {
                note = runCatching { com.etclabs.replay.desktop.data.LibraryFile.import(file) }.fold(
                    { "Added ${it.first} liked songs and ${it.second} playlists" }, { "Couldn't read that file: ${it.message}" })
            }
        }
    }
    note?.let { Text(it, color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
}

private fun chooseFile(save: Boolean): java.io.File? {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, if (save) "Export your REPLAY library" else "Import a REPLAY library", if (save) java.awt.FileDialog.SAVE else java.awt.FileDialog.LOAD)
    if (save) dialog.file = "REPLAY library.json" else dialog.setFilenameFilter { _, name -> name.endsWith(".json", ignoreCase = true) }
    dialog.isVisible = true
    val name = dialog.file ?: return null
    return java.io.File(dialog.directory, if (save && !name.endsWith(".json", true)) "$name.json" else name)
}

/** Windows-only preferences (the tray, notifications, starting with Windows) */
object DesktopPrefs {
    val closeToTray: Boolean get() = Settings.getBool("closeToTray", false)
    val notifySongs: Boolean get() = Settings.getBool("notifySongs", false)
    @Volatile var windowFocused: Boolean = true
    /** bumped when a tray setting changes, so the window's owner shows or hides the tray icon at once */
    var version by mutableStateOf(0)
    fun changed() { version++ }

    /** the installed REPLAY.exe (jpackage says where it is); null when run from the build */
    val appPath: String? get() = System.getProperty("jpackage.app-path")?.takeIf { java.io.File(it).isFile }

    private const val RunKey = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"

    /** REPLAY is in this Windows account's start-up list (the per-user Run key) */
    fun startsWithWindows(): Boolean = runCatching {
        val p = ProcessBuilder("reg", "query", RunKey, "/v", "REPLAY").redirectErrorStream(true).start()
        p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) && p.exitValue() == 0
    }.getOrDefault(false)

    fun setStartsWithWindows(on: Boolean) {
        val path = appPath ?: return
        runCatching {
            val cmd = if (on) listOf("reg", "add", RunKey, "/v", "REPLAY", "/t", "REG_SZ", "/d", "\"$path\"", "/f") else listOf("reg", "delete", RunKey, "/v", "REPLAY", "/f")
            ProcessBuilder(cmd).redirectErrorStream(true).start().waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
        }
    }
}

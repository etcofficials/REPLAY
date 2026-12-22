// NowPlayingV2.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.MixBook
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.media.RepeatMode
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch

/**
 * REPLAY 2.0 Now Playing for Windows. Left: the cover large over its own blurred colours (cross-fading with a gentle
 * zoom when the song changes), the title (opens the song's page) and artists (open the artist), the seek bar with both
 * times, shuffle, previous, play, next and repeat, then volume, the sound output, the sleep timer and the equalizer.
 * Right: Up Next, the Lyrics and songs Recommended for this one, as tabs.
 */
@Composable
fun NowPlayingPage(state: AppState) {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    val queue by Player.queue.collectAsState()
    val index by Player.index.collectAsState()
    val playing by Player.playing.collectAsState()
    val buffering by Player.buffering.collectAsState()
    val shuffle by Player.shuffle.collectAsState()
    val repeat by Player.repeat.collectAsState()
    val volume by Player.volume.collectAsState()
    val sleep by Player.sleepAt.collectAsState()
    val liked by Library.liked.collectAsState()
    val song = queue.getOrNull(index)
    if (song == null) {
        PageColumn { PageTitle("Now Playing"); EmptyNote("Nothing is playing. Pick a song from Home or Search and it shows here.") }
        return
    }
    val isLiked = liked.any { it.id == song.id }
    Box(Modifier.fillMaxSize()) {
        CoverBackdrop(song.thumbnail, t.background, Modifier.fillMaxSize(), strength = 0.8f)
        Row(Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 28.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(
                    song, transitionSpec = { (fadeIn(tween(500)) + scaleIn(tween(500), initialScale = 0.94f)) togetherWith fadeOut(tween(300)) },
                    contentKey = { it.id }, label = "npCover", modifier = Modifier.weight(1f, fill = false),
                ) { s ->
                    // the cover settles back a touch while paused
                    val breath by animateFloatAsState(if (playing) 1f else 0.96f, tween(400), label = "npBreath")
                    NetImage(s.thumbnail, Modifier.widthIn(max = 460.dp).aspectRatio(1f, matchHeightConstraintsFirst = true).graphicsLayer { scaleX = breath; scaleY = breath }, RoundedCornerShape(26.dp))
                }
                Spacer(Modifier.height(24.dp))
                Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(song.title, color = t.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { SongDetails.open(song) })
                            Row {
                                song.artists.forEachIndexed { i, (_, name) ->
                                    if (i > 0) Text(", ", color = t.inkSoft, fontSize = 16.sp)
                                    Text(name, color = t.inkSoft, fontSize = 16.sp, maxLines = 1,
                                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { state.openArtist = name; state.go(Page.Artist) })
                                }
                            }
                        }
                        IconButtonText(if (isLiked) "♥" else "♡", if (isLiked) "Remove from Liked Songs" else "Add to Liked Songs", active = isLiked) { scope.launch { Library.setLiked(song, !isLiked) } }
                        IconButtonText("+", "Add to a playlist") { PlaylistPicker.song = song }
                    }
                    Spacer(Modifier.height(10.dp))
                    Progress(song.duration)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButtonText("⤨", "Shuffle (Ctrl+S)", active = shuffle) { Player.setShuffle(!shuffle) }
                        IconButtonText("⏮", "Previous (Ctrl+←)", size = 44.dp) { Player.previous() }
                        PlayButton(playing, buffering, 66.dp)
                        IconButtonText("⏭", "Next (Ctrl+→)", size = 44.dp) { Player.next() }
                        IconButtonText(if (repeat == RepeatMode.ONE) "🔂" else "🔁", "Repeat (Ctrl+R): ${repeat.name.lowercase()}", active = repeat != RepeatMode.OFF) { Player.cycleRepeat() }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (volume < 0.01f) ReplayIcons.muted else ReplayIcons.volume, contentDescription = "Volume", tint = t.inkSoft, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        VolumeBar(volume, Modifier.weight(1f))
                        Spacer(Modifier.width(14.dp))
                        var menu by remember { mutableStateOf<String?>(null) }
                        Box {
                            Pill(if (sleep == null) "Sleep timer" else "Sleep timer on", primary = sleep != null) { menu = "sleep" }
                            DropdownMenu(expanded = menu == "sleep", onDismissRequest = { menu = null }) {
                                listOf(15, 30, 45, 60).forEach { m -> DropdownMenuItem(text = { Text("$m minutes") }, onClick = { Player.setSleepTimer(m); menu = null }) }
                                DropdownMenuItem(text = { Text("At the end of this song") }, onClick = { Player.setSleepTimer(-1); menu = null })
                                if (sleep != null) DropdownMenuItem(text = { Text("Turn off") }, onClick = { Player.setSleepTimer(null); menu = null })
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box {
                            Pill("Output", primary = false) { menu = "out" }
                            DropdownMenu(expanded = menu == "out", onDismissRequest = { menu = null }) {
                                val current = Settings.get("output", "System default")
                                remember { Player.outputs() }.forEach { name ->
                                    DropdownMenuItem(text = { Text((if (name == current) "●  " else "") + name) }, onClick = { Settings.put("output", name); Player.soundChanged(); menu = null })
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Pill("Equalizer", primary = false) { state.go(Page.Settings) }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(t.surface.copy(alpha = 0.5f)).padding(22.dp)) {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Up Next", "Lyrics", "Recommended").forEachIndexed { i, label -> Pill(label, primary = tab == i) { tab = i } }
                }
                Spacer(Modifier.height(14.dp))
                AnimatedContent(tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) }, label = "npTab", modifier = Modifier.fillMaxSize()) { which ->
                    when (which) {
                        0 -> QueuePanel()
                        1 -> LyricsView(song, large = false, modifier = Modifier.fillMaxSize())
                        else -> SongRecommendations(song)
                    }
                }
            }
        }
    }
}

/** the round play button: the accent, a pause sign while playing, three dots while the song is being fetched */
@Composable
internal fun PlayButton(playing: Boolean, buffering: Boolean, size: Dp) {
    val t = LocalTokens.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).hoverLift(1.06f).clip(RoundedCornerShape(50)).background(t.accent).pointerHoverIcon(PointerIcon.Hand).clickable { Player.toggle() },
    ) {
        if (buffering) Text("•••", color = t.onAccent, fontSize = (size.value * 0.24f).sp, fontWeight = FontWeight.Bold)
        else Icon(if (playing) ReplayIcons.pause else ReplayIcons.play, contentDescription = if (playing) "Pause" else "Play", tint = t.onAccent, modifier = Modifier.size(size * 0.52f))
    }
}

/** songs like [song]: REPLAY's song radio for it (its language, your taste, nothing already in the queue) */
@Composable
private fun SongRecommendations(song: Song) {
    val t = LocalTokens.current
    val queue by Player.queue.collectAsState()
    val recs by produceState<List<Song>?>(null, song.id) {
        value = runCatching { MixBook.songRadio(song) }.getOrDefault(emptyList()).filter { r -> r.id != song.id }.distinctBy { it.id }.take(25)
    }
    when {
        recs == null -> Column { Text("Finding songs like this one…", color = t.inkSoft, fontSize = 14.sp); repeat(6) { SkeletonRow() } }
        recs!!.isEmpty() -> EmptyNote("Nothing to recommend for this song right now.")
        else -> {
            val inQueue = remember(queue) { queue.map { it.id }.toSet() }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                SongList(recs!!.filter { it.id !in inQueue }.ifEmpty { recs!! }, "Recommended for ${song.title}", asRadio = true)
            }
        }
    }
}

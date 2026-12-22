// SongPages.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.MixBook
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.media.Search
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.launch

/** the song whose page is open (a title, a menu's "Song details", the player's title open it) */
object SongDetails {
    var song by mutableStateOf<Song?>(null)
    fun open(s: Song) { song = s }
}

/**
 * A song's page: the large cover over its own blurred colours, title, artists, album, release date and length as the
 * catalogue gives them, then Play, Play next, Add to queue, Like, Add to playlist, Download, Lyrics, the artist and the
 * album, and below: songs like it (REPLAY's song radio for it) and more from the artist. A fact the catalogue doesn't
 * have isn't shown; nothing is made up.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongPage(state: AppState) {
    val song = SongDetails.song ?: run { PageColumn { PageTitle("Song"); EmptyNote("Open a song's details from any list, the player or Now Playing.") }; return }
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    val liked by Library.liked.collectAsState()
    val isLiked = liked.any { it.id == song.id }
    val facts by produceState<SongFacts?>(null, song.id) { value = SongInfo.of(song) }
    val similar by produceState<List<Song>?>(null, song.id) { value = runCatching { MixBook.songRadio(song).filter { it.id != song.id }.take(20) }.getOrDefault(emptyList()) }
    val more by produceState<List<Song>?>(null, song.id) {
        val artist = song.artists.firstOrNull()?.second.orEmpty()
        value = if (artist.isBlank()) emptyList() else runCatching { Search.songs(artist).filter { it.id != song.id && it.artist.contains(artist, ignoreCase = true) }.take(16) }.getOrDefault(emptyList())
    }
    val history by Library.history.collectAsState()
    val plays = remember(history, song.id) { history.count { it.song.id == song.id } }
    Box(Modifier.fillMaxSize()) {
        CoverBackdrop(song.thumbnail, t.background, Modifier.fillMaxSize(), strength = 0.7f)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 40.dp, vertical = 32.dp)) {
            item("head") {
                Row(verticalAlignment = Alignment.Bottom) {
                    NetImage(song.thumbnail, Modifier.size(260.dp), RoundedCornerShape(22.dp))
                    Spacer(Modifier.width(32.dp))
                    Column(Modifier.weight(1f)) {
                        Text("SONG", color = t.inkSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text(song.title, color = t.ink, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Row {
                            song.artists.forEachIndexed { i, (_, name) ->
                                if (i > 0) Text(",  ", color = t.inkSoft, fontSize = 17.sp)
                                Text(name, color = t.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { state.openArtist = name; state.go(Page.Artist) })
                            }
                        }
                        val album = song.albumName ?: facts?.album
                        val line = listOfNotNull(
                            album, facts?.released, if (song.duration > 0) "%d:%02d".format(song.duration / 60, song.duration % 60) else null,
                            if (song.explicit) "Explicit" else null,
                        )
                        if (line.isNotEmpty()) Text(line.joinToString("  ·  "), color = t.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            item("actions") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 26.dp)) {
                    Pill(if (Player.current?.id == song.id) "Playing" else "▶  Play") { if (Player.current?.id != song.id) Player.playSongRadio(song) }
                    Pill("Play next", primary = false) { Player.playNext(song) }
                    Pill("Add to queue", primary = false) { Player.addToQueue(song) }
                    Pill(if (isLiked) "♥  Liked" else "♡  Like", primary = false) { scope.launch { Library.setLiked(song, !isLiked) } }
                    Pill("Add to playlist", primary = false) { PlaylistPicker.song = song }
                    Pill("Lyrics", primary = false) { if (Player.current?.id != song.id) Player.playSongRadio(song); state.go(Page.Lyrics) }
                    song.artists.firstOrNull()?.second?.takeIf { it.isNotBlank() }?.let { a -> Pill("View artist", primary = false) { state.openArtist = a; state.go(Page.Artist) } }
                    val album = song.albumName ?: facts?.album
                    if (song.albumId != null || album != null) Pill("View album", primary = false) {
                        state.openAlbumId = song.albumId; state.openAlbumQuery = if (song.albumId == null) "$album ${song.artist}" else null; state.go(Page.Album)
                    }
                    val downloaded = com.etclabs.replay.desktop.data.Downloads.isDownloaded(song.id)
                    Pill(if (downloaded) "Downloaded ✓" else "Download", primary = false) { if (!downloaded) com.etclabs.replay.desktop.data.Downloads.download(song) }
                }
            }
            item("info") {
                val bits = listOfNotNull(
                    facts?.views?.let { "%,d plays on the catalogue".format(it) },
                    facts?.channel?.let { "Published by $it" },
                    if (plays > 0) "You've played it $plays ${if (plays == 1) "time" else "times"}" else "You haven't played it yet",
                    if (isLiked) "In your Liked Songs" else null,
                )
                Text(bits.joinToString("   ·   "), color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp))
            }
            item("similar") { SongShelf("Songs like this", "REPLAY's song radio for it: its language, near your taste", similar, state) }
            item("more") { SongShelf("More from ${song.artists.firstOrNull()?.second ?: "this artist"}", null, more, state) }
            item("end") { Spacer(Modifier.height(40.dp)) }
        }
    }
}

/** a row of songs on a page: their covers lift under the pointer; a click opens that song's page */
@Composable
private fun SongShelf(title: String, subtitle: String?, songs: List<Song>?, state: AppState) {
    val t = LocalTokens.current
    Column(Modifier.padding(top = 30.dp)) {
        Text(title, color = t.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = t.inkSoft, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        when {
            songs == null -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { repeat(6) { Box(Modifier.size(150.dp).clip(RoundedCornerShape(14.dp)).background(t.elevated)) } }
            songs.isEmpty() -> EmptyNote("Nothing found for this right now.")
            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(songs, key = { it.id }) { s ->
                    Column(Modifier.width(150.dp).hoverLift().pointerHoverIcon(PointerIcon.Hand).clickable { SongDetails.open(s) }) {
                        NetImage(s.thumbnail, Modifier.size(150.dp), RoundedCornerShape(14.dp))
                        Text(s.title, color = t.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        Text(s.artist, color = t.inkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/**
 * The Lyrics page: the playing song's words, large, over its blurred cover. Timed lyrics follow the music (the line being
 * sung is lit and kept in view; clicking a line jumps there; scrolling yourself pauses the following for a moment).
 * Lyrics without timing are shown as plain text and say so; none at all says so too.
 */
@Composable
fun LyricsPage(state: AppState) {
    val t = LocalTokens.current
    val queue by Player.queue.collectAsState()
    val index by Player.index.collectAsState()
    val song = queue.getOrNull(index)
    Box(Modifier.fillMaxSize()) {
        CoverBackdrop(song?.thumbnail, t.background, Modifier.fillMaxSize(), strength = 0.75f)
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song != null) NetImage(song.thumbnail, Modifier.size(56.dp), RoundedCornerShape(12.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(song?.title ?: "Lyrics", color = t.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(enabled = song != null) { song?.let { SongDetails.open(it) } })
                    Text(song?.artist ?: "Play a song to see its lyrics", color = t.inkSoft, fontSize = 14.sp, maxLines = 1)
                }
                Pill("Now Playing", primary = false) { state.go(Page.NowPlaying) }
            }
            Spacer(Modifier.height(18.dp))
            if (song != null) LyricsView(song, large = true, modifier = Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** a song's lyrics, following the music when they're timed; [large] for the Lyrics page, smaller for Now Playing */
@Composable
fun LyricsView(song: Song, large: Boolean, modifier: Modifier = Modifier) {
    val t = LocalTokens.current
    val lyrics by produceState<SongLyrics?>(null, song.id) { value = FullLyrics.of(song) }
    val size = (com.etclabs.replay.desktop.data.Settings.getFloat("lyricsSize", 1f)).coerceIn(0.8f, 1.4f)
    androidx.compose.animation.Crossfade(lyrics, animationSpec = tween(350), label = "lyrics", modifier = modifier) { l ->
        when (l) {
            null -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = t.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp))
                Text("Looking for lyrics…", color = t.inkSoft, fontSize = 15.sp)
            }
            SongLyrics.None -> EmptyNote("No lyrics for this song yet. REPLAY uses LRCLIB, a free lyrics library; this song isn't in it.")
            is SongLyrics.Unreachable -> EmptyNote("Lyrics couldn't be loaded: ${l.why}. They'll be tried again next time.")
            is SongLyrics.Plain -> Column(Modifier.fillMaxSize()) {
                Text("These lyrics aren't timed, so they don't follow the music.", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.padding(bottom = 12.dp))
                LazyColumn(Modifier.fillMaxSize()) {
                    items(l.text) { line -> Text(line, color = t.ink.copy(alpha = 0.9f), fontSize = (if (large) 24 else 16).sp * size, lineHeight = (if (large) 34 else 24).sp * size, fontWeight = FontWeight.Medium) }
                }
            }
            is SongLyrics.Synced -> SyncedLines(l.lines, large, size)
        }
    }
}

@Composable
private fun SyncedLines(lines: List<com.etclabs.replay.desktop.media.LyricLine>, large: Boolean, size: Float) {
    val t = LocalTokens.current
    val pos by Player.positionMs.collectAsState()
    // only the line number is read by the page, so the words repaint when the line changes, not with every tick
    val current by remember(lines) { derivedStateOf { lines.indexOfLast { it.timeMs <= pos + 150 } } }
    val list = rememberLazyListState()
    var manualUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) manualUntil = System.currentTimeMillis() + 4_000 }
    LaunchedEffect(current) { if (current >= 0 && System.currentTimeMillis() > manualUntil) list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(if (large) 18.dp else 12.dp), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 200.dp)) {
        itemsIndexed(lines) { i, l ->
            val on = i == current
            val color by animateColorAsState(if (on) t.ink else if (i < current) t.inkSoft.copy(alpha = 0.5f) else t.ink.copy(alpha = 0.55f), tween(320), label = "line")
            val scale by animateFloatAsState(if (on) 1f else 0.94f, tween(320), label = "lineScale")
            Text(
                l.text, color = color, fontSize = (if (large) 30 else 18).sp * size, lineHeight = (if (large) 40 else 26).sp * size, fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
                    .pointerHoverIcon(PointerIcon.Hand).clickable { Player.seekTo(l.timeMs) },
            )
        }
    }
}

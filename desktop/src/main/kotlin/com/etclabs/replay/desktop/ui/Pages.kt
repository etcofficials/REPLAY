// Pages.kt
// REPLAY for Windows (ETC Labs). Home, Search, Library and its lists, Profile and Settings.

package com.etclabs.replay.desktop.ui

import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import androidx.compose.foundation.layout.widthIn
import com.etclabs.replay.design.glass
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.BuildConfig
import com.etclabs.replay.desktop.data.Account
import com.etclabs.replay.desktop.data.Cloud
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.data.Playlist
import com.etclabs.replay.desktop.media.DiscordPresence
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.media.Search
import com.etclabs.replay.desktop.media.Tools
import com.etclabs.replay.desktop.theme.LocalTokens
import com.etclabs.replay.desktop.theme.ThemeName
import com.etclabs.replay.desktop.theme.Themes
import kotlinx.coroutines.launch
import java.time.LocalTime

@Composable
fun PageColumn(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp)) { content() }
}

@Composable
fun PageTitle(text: String, sub: String? = null) {
    val t = LocalTokens.current
    Text(text, color = t.ink, fontSize = 32.sp, fontWeight = FontWeight.Bold)
    if (sub != null) Text(sub, color = t.inkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
fun songMenu(song: Song): List<Pair<String, () -> Unit>> {
    val scope = rememberCoroutineScope()
    val liked = Library.isLiked(song.id)
    return listOf(
        "Play next" to { Player.playNext(song) },
        "Add to queue" to { Player.addToQueue(song) },
        (if (liked) "Remove from Liked Songs" else "Add to Liked Songs") to { scope.launch { Library.setLiked(song, !liked) } },
        "Add to playlist…" to { PlaylistPicker.song = song },
        "Song details" to { SongDetails.open(song) },
        (if (com.etclabs.replay.desktop.data.Downloads.isDownloaded(song.id)) "Remove download" else "Download") to {
            if (com.etclabs.replay.desktop.data.Downloads.isDownloaded(song.id)) com.etclabs.replay.desktop.data.Downloads.remove(song) else com.etclabs.replay.desktop.data.Downloads.download(song)
        },
    )
}

@Composable
/** a list of songs; [asRadio]: each song picked plays its own radio (search, history), else the list from there */
fun SongList(songs: List<Song>, title: String, asRadio: Boolean = true) {
    val index by Player.index.collectAsState()
    val queue by Player.queue.collectAsState()
    val liked by Library.liked.collectAsState()
    val currentId = queue.getOrNull(index)?.id
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        songs.forEachIndexed { i, s ->
            SongRow(s, i, s.id == currentId, liked.any { it.id == s.id }, onPlay = { if (asRadio) Player.playSongRadio(s) else Player.play(songs, i, title) }, menu = songMenu(s))
        }
    }
}

// ---- Home

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomePage(state: AppState) {
    val t = LocalTokens.current
    val session by Account.session.collectAsState()
    val history by Library.history.collectAsState()
    val playlists by Library.playlists.collectAsState()
    val liked by Library.liked.collectAsState()
    val hour = LocalTime.now().hour
    val greeting = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Late night" }
    val daylist = remember(history) { Library.daylist(hour) }
    val recent = remember(history) { Library.recentSongs(12) }
    val partName = listOf("Morning", "Afternoon", "Evening", "Night")[Library.dayPart(hour)]
    PageColumn {
        Text(greeting + ",", color = t.inkSoft, fontSize = 16.sp)
        Text(session?.username ?: "Listener", color = t.ink, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Text("Your music. Your moment.", color = t.inkSoft, fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        // search box that opens Search
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.width(520.dp).height(46.dp).clip(RoundedCornerShape(50)).background(t.input).border(1.dp, t.border, RoundedCornerShape(50))
                .pointerHoverIcon(PointerIcon.Hand).clickable { state.go(Page.Search); state.focusSearch++ }.padding(horizontal = 18.dp),
        ) { Text("⌕  Search for songs, albums, artists…   Ctrl+F", color = t.inkSoft, fontSize = 14.sp) }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile("♥", "Liked", "${liked.size}") { state.go(Page.Liked) }
            QuickTile("≡", "Playlists", "${playlists.size}") { state.go(Page.Playlists) }
            QuickTile("↺", "History", "Recently") { state.go(Page.Recent) }
            QuickTile("◐", "Blend", "With friends") { state.go(Page.Blend) }
        }
        // the December recap, only when this account's real listening makes one
        val recap = remember(history) { com.etclabs.replay.desktop.data.Recap.compute(history) }
        if (recap != null) {
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.width(520.dp).clip(RoundedCornerShape(18.dp))
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(t.accent.copy(alpha = 0.35f), t.card)))
                    .border(1.dp, t.border, RoundedCornerShape(18.dp)).pointerHoverIcon(PointerIcon.Hand).clickable { state.go(Page.Recap) }.padding(18.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (recap.isFinal) "Your December 2026 recap" else "Your December recap so far", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("${recap.totalMinutes / 60} hours of music · ${recap.songs} songs", color = t.inkSoft, fontSize = 13.sp)
                }
                Text("›", color = t.ink, fontSize = 26.sp)
            }
        }
        // suggestions from this account's own listening (made when Home opens, kept six hours)
        val recs by androidx.compose.runtime.produceState<List<com.etclabs.replay.desktop.data.RecRow>?>(null, history.size / 20) {
            value = runCatching { com.etclabs.replay.desktop.data.Recommend.rows() }.getOrDefault(emptyList())
        }
        if (recs == null && history.isNotEmpty()) {
            SectionTitle("Suggested for you")
            EmptyNote("Finding songs that fit your listening…")
        } else {
            recs.orEmpty().forEach { row ->
                SectionTitle(row.title)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(row.songs) { i, s -> TileCard(s.title, s.artist, s.thumbnail, 168.dp) { Player.play(row.songs, i) } }
                }
            }
        }
        if (daylist.isNotEmpty()) {
            SectionTitle("Daylist")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.card).border(1.dp, t.border, RoundedCornerShape(18.dp)).padding(18.dp),
            ) {
                NetImage(daylist.first().thumbnail, Modifier.size(96.dp), RoundedCornerShape(12.dp))
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text("$partName Daylist", color = t.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("What you play at this time of day · ${daylist.size} songs", color = t.inkSoft, fontSize = 13.sp)
                }
                Pill("Play") { Player.play(daylist) }
                Spacer(Modifier.width(8.dp))
                Pill("Open", primary = false) { com.etclabs.replay.desktop.data.Collections.showReady("daylist", "$partName Daylist", daylist); state.go(Page.Mix) }
            }
        }
        if (recent.isNotEmpty()) {
            SectionTitle("Continue listening", "See all") { state.go(Page.Recent) }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(recent) { i, s -> TileCard(s.title, s.artist, s.thumbnail, 168.dp) { Player.play(recent, i) } }
            }
        }
        if (playlists.isNotEmpty()) {
            SectionTitle("Your playlists", "See all") { state.go(Page.Playlists) }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(playlists.take(12)) { p -> TileCard(p.name, "${p.songs.size} songs", p.thumbnail, 168.dp) { state.openPlaylist = p; state.go(Page.PlaylistDetail) } }
            }
        }
        if (recent.isEmpty() && playlists.isEmpty()) {
            SectionTitle("Start here")
            EmptyNote(if (session == null) "Search for any song to start listening. Sign in to your ETC Account in Settings to bring your REPLAY library, likes and Blends from Android." else "Your REPLAY library is empty so far. Search for a song to start; what you play here and on Android shows up on both.")
        }
    }
}

@Composable
private fun QuickTile(glyph: String, label: String, value: String, onClick: () -> Unit) {
    val t = LocalTokens.current
    Column(Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).background(t.card).border(1.dp, t.border, RoundedCornerShape(16.dp)).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(16.dp)) {
        Text(glyph, color = t.accent, fontSize = 20.sp)
        Spacer(Modifier.height(8.dp))
        Text(label, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = t.inkSoft, fontSize = 12.sp)
    }
}

/**
 * A collection of songs: a mood, a genre, a language, a mix or a row's "See all". It reads what [Collections] has
 * (made in REPLAY's own scope and kept for the day): while it's being made, how long so far; when it's ready, the songs
 * with Play, Shuffle and Refresh; when something went wrong, what it was, never a made-up reason.
 */
@Composable
fun MixPage(state: AppState) {
    val t = LocalTokens.current
    val spec by com.etclabs.replay.desktop.data.Collections.open.collectAsState()
    val s = spec ?: run { PageColumn { PageTitle("Collection"); EmptyNote("Pick a mood, a genre or a row's See all to open it here.") }; return }
    val st by remember(s.key) { com.etclabs.replay.desktop.data.Collections.state(s.key) }.collectAsState()
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PageTitle(s.title, when (val x = st) {
                    is com.etclabs.replay.desktop.data.Collections.State.Ready -> "${x.songs.size} songs" + (s.subtitle?.let { " · $it" } ?: "")
                    else -> s.subtitle
                })
            }
            if (st !is com.etclabs.replay.desktop.data.Collections.State.Making) Pill("Refresh", primary = false) { com.etclabs.replay.desktop.data.Collections.refresh(s) }
        }
        Spacer(Modifier.height(14.dp))
        when (val x = st) {
            is com.etclabs.replay.desktop.data.Collections.State.Making -> {
                val seconds by androidx.compose.runtime.produceState(0, x.since) { while (true) { value = ((System.currentTimeMillis() - x.since) / 1000).toInt(); kotlinx.coroutines.delay(1000) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = t.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Finding songs in the music catalogue and ranking them for you… ${seconds}s", color = t.ink, fontSize = 14.sp)
                        Text("The first time each day this can take up to a minute; after that it opens at once. You can leave this page; it keeps going.", color = t.inkSoft, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(18.dp))
                repeat(8) { SkeletonRow() }
            }
            is com.etclabs.replay.desktop.data.Collections.State.Failed -> EmptyNote(x.reason)
            is com.etclabs.replay.desktop.data.Collections.State.Ready -> {
                androidx.compose.runtime.LaunchedEffect(x.songs) { Player.warm(x.songs.take(1)) }
                Row {
                    Pill("Play") { Player.play(x.songs, 0, s.title) }; Spacer(Modifier.width(8.dp))
                    Pill("Shuffle", primary = false) { Player.play(x.songs.shuffled(), 0, s.title) }
                }
                Spacer(Modifier.height(16.dp))
                SongList(x.songs, s.title, asRadio = false)
            }
        }
    }
}

/** a soft placeholder row while songs are on their way */
@Composable
internal fun SkeletonRow() {
    val t = LocalTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(t.elevated))
        Spacer(Modifier.width(12.dp))
        Column {
            Box(Modifier.width(220.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(t.elevated))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.width(140.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(t.elevated.copy(alpha = 0.6f)))
        }
    }
}

// ---- Search

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchPage(state: AppState) {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.focusSearch) { runCatching { focus.requestFocus() } }
    fun go() {
        if (query.isBlank()) return
        searching = true; searched = true
        scope.launch { results = Search.songs(query); searching = false }
    }
    // opened from a saved album or artist: their songs are searched straight away
    LaunchedEffect(state.pendingSearch) {
        state.pendingSearch?.let { q -> query = q; state.pendingSearch = null; go() }
    }
    // REPLAY 2.0: the same cherry-blossom Search as Android: the mountain at dusk and the pagoda behind the heading and
    // the field, then Explore by Mood (each mood made personal by the shared engine) and Explore by Genre
    // the playing song's colours lead the page, as on Home
    val queueNow by Player.queue.collectAsState()
    val indexNow by Player.index.collectAsState()
    val palette by com.etclabs.replay.desktop.theme.SongColors.palette.collectAsState()
    val playingNow = queueNow.getOrNull(indexNow)
    val colours = if (playingNow == null) com.etclabs.replay.design.SongColours.Replay else com.etclabs.replay.design.SongColours(palette.primary, palette.secondary, palette.deep)
    // Search keeps its own Japanese evening colours; the playing song only leans the accent a little toward its colour
    val pageColour = com.etclabs.replay.design.JapanPalette.page
    val searchAccent by androidx.compose.animation.animateColorAsState(if (playingNow == null) com.etclabs.replay.design.JapanPalette.accent else androidx.compose.ui.graphics.lerp(com.etclabs.replay.design.JapanPalette.accent, colours.accent, 0.3f), androidx.compose.animation.core.tween(1_400), label = "searchAccent")
    val look = com.etclabs.replay.design.Look(accent = searchAccent, ink = Color.White, inkSoft = Color.White.copy(alpha = 0.7f), page = pageColour)
    val lib = com.etclabs.replay.desktop.data.MixBook.library
    val trendingSearches by androidx.compose.runtime.produceState<List<String>>(emptyList()) { value = runCatching { lib.topSearches() }.getOrDefault(emptyList()) }
    val scroll = rememberScrollState()
    // made in REPLAY's own scope (see Collections), so opening the page never cancels the work
    fun openSongs(title: String, load: suspend () -> List<Song>) { com.etclabs.replay.desktop.data.Collections.show(com.etclabs.replay.desktop.data.Collections.Spec("s:" + title, title, null) { load() }); state.go(Page.Mix) }
    Column(Modifier.fillMaxSize().background(pageColour).verticalScroll(scroll)) {
        val motion = rememberSceneMotion()
        Box(Modifier.fillMaxWidth().height(if (results.isEmpty() && !searching) 440.dp else 260.dp).then(motion.stir)) {
            // Mount Fuji, the Chureito Pagoda and cherry trees (Olivier Bruchez, CC BY-SA 2.0), graded to a pink evening,
            // the same every time; the playing song only tints the light
            com.etclabs.replay.design.JapanVista(
                songTint = playingNow?.let { palette.primary },
                animate = motion.active && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused && !com.etclabs.replay.desktop.data.Settings.getBool("reduceMotion", false) && scroll.value < 300,
                modifier = Modifier.fillMaxSize(), petalFps = 15,
            ) { SearchPhoto() }
            Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp), verticalArrangement = Arrangement.Bottom) {
                Text("Search", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
                Text("Explore music, artists, albums and more.", color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, modifier = Modifier.padding(bottom = 18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().height(54.dp).glass(look, 27.dp, glow = 0.25f).padding(start = 20.dp, end = 10.dp),
                ) {
                    com.etclabs.replay.design.LineIcon(com.etclabs.replay.design.Glyph.Search, Color.White, 22.dp)
                    Spacer(Modifier.width(12.dp))
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(t.accent),
                        modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged { state.typing = it.isFocused }
                            .onKeyEvent { if (it.key == Key.Enter) { go(); true } else false },
                        decorationBox = { inner -> if (query.isEmpty()) Text("Search for tracks, albums, artists…", color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp); inner() },
                    )
                    if (query.isNotEmpty()) IconButtonText("✕", "Clear", size = 28.dp) { query = ""; results = emptyList(); searched = false }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            when {
                !Tools.ready -> Box(Modifier.padding(20.dp)) { EmptyNote("Search needs REPLAY's playback helpers (yt-dlp and ffmpeg), which weren't found. Reinstall REPLAY for Windows.") }
                searching -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = t.accent) }
                searched && results.isEmpty() -> Box(Modifier.padding(20.dp)) { EmptyNote("Nothing found for \"$query\". Try other words.") }
                results.isNotEmpty() -> Box(Modifier.padding(horizontal = 20.dp)) { SongList(results, "Search", asRadio = true) }
                else -> {
                    if (trendingSearches.isNotEmpty()) {
                        com.etclabs.replay.design.SectionTitle("Trending searches", look, glyph = com.etclabs.replay.design.Glyph.Sparkle)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
                            trendingSearches.take(12).forEach { q ->
                                Text(q, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.09f)).pointerHoverIcon(PointerIcon.Hand).clickable { query = q; go() }.padding(horizontal = 14.dp, vertical = 9.dp))
                            }
                        }
                    }
                    com.etclabs.replay.design.SectionTitle("Explore by Mood", look, subtitle = "In your languages, near your taste")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
                        com.etclabs.replay.design.MoodChips.filter { it.mood != null }.forEach { m ->
                            com.etclabs.replay.design.CategoryCover(m.label, m.color, width = 180.dp, height = 100.dp) {
                                com.etclabs.replay.desktop.data.Collections.show(com.etclabs.replay.desktop.data.Collections.mood(m.mood!!, m.label)); state.go(Page.Mix)
                            }
                        }
                    }
                    com.etclabs.replay.design.SectionTitle("Explore by Language", look, subtitle = "Popular right now, artists you play first")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
                        DesktopLanguages.forEach { (lang, color) ->
                            val cover by androidx.compose.runtime.produceState<String?>(null, lang) { value = runCatching { lib.trending(lang).firstOrNull()?.artwork }.getOrNull() }
                            val title = if (lang == "hindi") "Bollywood & Hindi" else com.etclabs.replay.intel.Languages.display(lang) + " Music"
                            com.etclabs.replay.design.CategoryCover(title, Color(color), width = 220.dp, height = 110.dp, artwork = cover?.let { url -> { NetImage(url, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) } }) {
                                openSongs(title) {
                                    val items = lib.trending(lang).take(25)
                                    coroutineScope { items.map { async { runCatching { lib.playable(it) }.getOrNull() } }.awaitAll() }.filterNotNull().map(com.etclabs.replay.desktop.data.MixBook::songOf)
                                }
                            }
                        }
                    }
                    com.etclabs.replay.design.SectionTitle("Explore by Genre", look)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
                        DesktopGenres.forEachIndexed { i, g ->
                            com.etclabs.replay.design.CategoryCover(g, GenreColours[i % GenreColours.size], width = 220.dp, height = 110.dp) {
                                // the catalogue's own playlists for the genre
                                com.etclabs.replay.desktop.data.Collections.show(com.etclabs.replay.desktop.data.Collections.search("genre:$g", g, "$g songs")); state.go(Page.Mix)
                            }
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}

/** the languages Explore by Language offers, each with its colour */
private val DesktopLanguages = listOf(
    "punjabi" to 0xFFD9963F, "hindi" to 0xFFD9576B, "english" to 0xFF4F7FD9, "haryanvi" to 0xFF6FA35A,
    "bhojpuri" to 0xFFB86BD9, "tamil" to 0xFFD97A4F, "telugu" to 0xFF4FB5B0, "marathi" to 0xFFC9A24A,
)

private val GenreColours = listOf(Color(0xFF8C6BD9), Color(0xFFD96B8C), Color(0xFF4F9FD9), Color(0xFFD9A24F), Color(0xFF5FB58C), Color(0xFFB85FD9), Color(0xFFD9744F), Color(0xFF4FB5B0))

/** the genres Search offers on Windows (the catalogue's own names for them) */
private val DesktopGenres = listOf(
    "Punjabi", "Bollywood", "Devotional", "Haryanvi", "Hip-Hop", "Pop", "Dance & Electronic", "Indie",
    "Lo-fi", "Romance", "Sufi & Ghazal", "Rock & Metal", "Country & Americana", "African", "Jazz", "Classical",
)

// ---- Library

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryPage(state: AppState) {
    val t = LocalTokens.current
    val liked by Library.liked.collectAsState()
    val playlists by Library.playlists.collectAsState()
    val albums by Library.albums.collectAsState()
    val artists by Library.artists.collectAsState()
    val history by Library.history.collectAsState()
    val status by Library.status.collectAsState()
    val scope = rememberCoroutineScope()
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { PageTitle("Your Library", status.ifBlank { "All your music, in one place." }) }
            if (Account.session.value != null) Pill("Sync now", primary = false) { scope.launch { Library.sync() } }
        }
        Spacer(Modifier.height(18.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LibTile("♥", "Liked Songs", liked.size) { state.go(Page.Liked) }
            LibTile("≡", "Playlists", playlists.size) { state.go(Page.Playlists) }
            LibTile("◉", "Albums", albums.size) { state.go(Page.Albums) }
            LibTile("☺", "Artists", artists.size) { state.go(Page.Artists) }
            LibTile("↺", "Recently Played", history.map { it.song.id }.distinct().size) { state.go(Page.Recent) }
        }
        if (Account.session.value == null) {
            Spacer(Modifier.height(18.dp))
            EmptyNote("Local mode: what you like and play is kept on this PC. Sign in to your ETC Account (Settings) to sync with REPLAY on Android.")
        }
    }
}

@Composable
private fun LibTile(glyph: String, label: String, count: Int, onClick: () -> Unit) {
    val t = LocalTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.width(260.dp).height(92.dp).clip(RoundedCornerShape(18.dp)).background(t.card).border(1.dp, t.border, RoundedCornerShape(18.dp))
            .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 20.dp),
    ) {
        Text(glyph, color = t.accent, fontSize = 26.sp)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(label, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("%,d".format(count), color = t.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun LikedPage(state: AppState) {
    val liked by Library.liked.collectAsState()
    var filter by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(0) }
    val shown = remember(liked, filter, sort) {
        liked.filter { filter.isBlank() || it.title.contains(filter, true) || it.artist.contains(filter, true) }.let { l ->
            when (sort) { 1 -> l.sortedBy { it.title.lowercase() }; 2 -> l.sortedBy { it.artist.lowercase() }; else -> l }
        }
    }
    ListPage("Liked Songs", "${liked.size} songs", shown, filter, { filter = it }, sort, { sort = it }, state)
}

@Composable
fun RecentPage() {
    val history by Library.history.collectAsState()
    // the last 150 songs (the whole history is kept and synced; a page of 400+ rows with artwork was too heavy)
    val songs = remember(history) { history.map { it.song }.distinctBy { it.id }.take(150) }
    PageColumn {
        PageTitle("Recently Played", "Your last ${songs.size} songs, from REPLAY on this PC and your other devices")
        Spacer(Modifier.height(14.dp))
        if (songs.isEmpty()) EmptyNote("Nothing played yet.") else {
            Pill("Play all") { Player.play(songs, 0, "Recently played") }
            Spacer(Modifier.height(12.dp))
            SongList(songs, "Recent", asRadio = true)
        }
    }
}

@Composable
private fun ListPage(title: String, sub: String, songs: List<Song>, filter: String, onFilter: (String) -> Unit, sort: Int, onSort: (Int) -> Unit, state: AppState) {
    PageColumn {
        PageTitle(title, sub)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Play", enabled = songs.isNotEmpty()) { Player.play(songs) }
            Pill("Shuffle", primary = false, enabled = songs.isNotEmpty()) { Player.setShuffle(true); Player.play(songs.shuffled()) }
            Spacer(Modifier.width(12.dp))
            OutlinedTextField(filter, onFilter, placeholder = { Text("Filter") }, singleLine = true, modifier = Modifier.width(240.dp).onFocusChanged { state.typing = it.isFocused })
            listOf("Recent", "Title", "Artist").forEachIndexed { i, s -> Pill(s, primary = sort == i) { onSort(i) } }
        }
        Spacer(Modifier.height(14.dp))
        if (songs.isEmpty()) EmptyNote(if (filter.isBlank()) "Nothing here yet." else "No songs match \"$filter\".") else SongList(songs, title)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistsPage(state: AppState) {
    val playlists by Library.playlists.collectAsState()
    PageColumn {
        PageTitle("Playlists", "${playlists.size} playlists")
        Spacer(Modifier.height(10.dp))
        Pill("New playlist") { PlaylistPicker.creating = true }
        Spacer(Modifier.height(16.dp))
        if (playlists.isEmpty()) EmptyNote("No playlists yet. Playlists you make in REPLAY on Android appear here once you're signed in.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            playlists.forEach { p -> TileCard(p.name, "${p.songs.size} songs", p.thumbnail) { state.openPlaylist = p; state.go(Page.PlaylistDetail) } }
        }
    }
}

@Composable
fun PlaylistDetailPage(state: AppState) {
    val p = state.openPlaylist ?: return
    PageColumn {
        Row(verticalAlignment = Alignment.Bottom) {
            NetImage(p.thumbnail, Modifier.size(180.dp), RoundedCornerShape(16.dp))
            Spacer(Modifier.width(22.dp))
            Column {
                Text("PLAYLIST", color = LocalTokens.current.inkSoft, fontSize = 12.sp, letterSpacing = 2.sp)
                PageTitle(p.name, "${p.songs.size} songs")
                Spacer(Modifier.height(12.dp))
                Row { Pill("Play", enabled = p.songs.isNotEmpty()) { Player.play(p.songs) }; Spacer(Modifier.width(8.dp)); Pill("Shuffle", primary = false) { Player.setShuffle(true); Player.play(p.songs.shuffled()) } }
                Spacer(Modifier.height(8.dp))
                Row {
                    Pill("Rename", primary = false) { PlaylistPicker.renaming = p }
                    Spacer(Modifier.width(8.dp))
                    Pill("Delete", primary = false) { PlaylistPicker.deleting = p }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        PlaylistSongs(state, p)
    }
}

/** a playlist's songs with their own menu: play, remove, move up or down (saved to REPLAY Cloud, newest change wins) */
@Composable
private fun PlaylistSongs(state: AppState, p: Playlist) {
    val scope = rememberCoroutineScope()
    val index by Player.index.collectAsState()
    val queue by Player.queue.collectAsState()
    val liked by Library.liked.collectAsState()
    val currentId = queue.getOrNull(index)?.id
    fun save(songs: List<Song>) {
        val updated = p.copy(songs = songs, thumbnail = p.thumbnail ?: songs.firstOrNull()?.thumbnail)
        state.openPlaylist = updated
        scope.launch { Library.savePlaylist(p.id, p.name, songs) }
    }
    if (p.songs.isEmpty()) EmptyNote("No songs yet. Right-click any song and choose Add to playlist.")
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        p.songs.forEachIndexed { i, s ->
            val base = songMenu(s)
            val ops = buildList {
                addAll(base)
                add("Remove from this playlist" to { save(p.songs.filterIndexed { j, _ -> j != i }) })
                if (i > 0) add("Move up" to { save(p.songs.toMutableList().apply { add(i - 1, removeAt(i)) }) })
                if (i < p.songs.lastIndex) add("Move down" to { save(p.songs.toMutableList().apply { add(i + 1, removeAt(i)) }) })
            }
            // REPLAY 2.0: one song picked plays first, then its own radio; the playlist's Play plays it in order
            SongRow(s, i, s.id == currentId, liked.any { it.id == s.id }, onPlay = { if (s.id == currentId) Player.toggle() else Player.playSongRadio(s) }, menu = ops)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SavedPage(title: String, albums: Boolean, state: AppState) {
    val list by (if (albums) Library.albums else Library.artists).collectAsState()
    PageColumn {
        PageTitle(title, "${list.size} saved")
        Spacer(Modifier.height(16.dp))
        if (list.isEmpty()) EmptyNote("Nothing saved yet. ${title} you save in REPLAY on Android appear here.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            list.forEach { s ->
                TileCard(s.title, s.subtitle, s.thumbnail) {
                    // a saved album opens its own page (found in the catalogue by its name and artist); an artist theirs
                    if (albums) { state.openAlbumId = null; state.openAlbumQuery = "${s.title} ${s.subtitle}".trim(); state.go(Page.Album) }
                    else { state.openArtist = s.title; state.go(Page.Artist) }
                }
            }
        }
    }
}

@Composable
fun NotYetPage(title: String, text: String) {
    PageColumn {
        PageTitle(title)
        Spacer(Modifier.height(16.dp))
        EmptyNote(text)
    }
}

// ---- Profile

@Composable
fun ProfilePage(state: AppState) {
    val t = LocalTokens.current
    val session by Account.session.collectAsState()
    val history by Library.history.collectAsState()
    val liked by Library.liked.collectAsState()
    val playlists by Library.playlists.collectAsState()
    val top = remember(history) { Library.topArtists() }
    val totalMs = remember(history) { history.sumOf { it.playMs } }
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(120.dp).clip(CircleShape).background(t.elevated).border(3.dp, t.accent, CircleShape), contentAlignment = Alignment.Center) {
                Text((session?.username ?: "?").take(1).uppercase(), color = t.accent, fontSize = 48.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(24.dp))
            Column {
                Text(session?.username ?: "Not signed in", color = t.ink, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                session?.replayId?.let { Text("PROFILE  USR#$it", color = t.inkSoft, fontSize = 14.sp, letterSpacing = 1.sp) }
                if (session == null) Pill("Sign in", modifier = Modifier.padding(top = 10.dp)) { state.go(Page.Settings) }
            }
        }
        SectionTitle("Your listening")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Stat("${history.size}", "recent plays")
            Stat("%dh %02dm".format(totalMs / 3_600_000, totalMs / 60_000 % 60), "listening time")
            Stat("${liked.size}", "liked songs")
            Stat("${playlists.size}", "playlists")
        }
        if (top.isNotEmpty()) {
            SectionTitle("Favourite artists")
            Text(top.joinToString("   ·   ") { "${it.first} (${it.second})" }, color = t.inkSoft, fontSize = 14.sp)
        }
        SectionTitle("Blend")
        Pill("Open your Blends", primary = false) { state.go(Page.Blend) }
    }
}

@Composable
internal fun Stat(value: String, label: String) {
    val t = LocalTokens.current
    Column(Modifier.width(180.dp).clip(RoundedCornerShape(16.dp)).background(t.card).padding(18.dp)) {
        Text(value, color = t.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(label, color = t.inkSoft, fontSize = 12.sp)
    }
}

// ---- Settings

@Composable
fun SettingsPage(state: AppState) {
    val t = LocalTokens.current
    val session by Account.session.collectAsState()
    val discord by DiscordPresence.state.collectAsState()
    // held here, not in the forms: registering signs in at once, which swaps the forms for the signed-in view
    var codes by remember { mutableStateOf<List<String>>(emptyList()) }
    PageColumn {
        PageTitle("Settings")
        SectionTitle("Theme")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeName.entries.forEach { n ->
                val sample = Themes.of(n, true)
                val on = Settings.get("theme", ThemeName.MIDNIGHT_DARK.name) == n.name
                Column(
                    Modifier.width(132.dp).clip(RoundedCornerShape(14.dp)).background(sample.background)
                        .border(if (on) 2.dp else 1.dp, if (on) sample.accent else sample.border, RoundedCornerShape(14.dp))
                        .pointerHoverIcon(PointerIcon.Hand).clickable { state.onTheme(n) }.padding(12.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp)).background(sample.card)) {
                        Box(Modifier.padding(8.dp).size(20.dp).clip(RoundedCornerShape(5.dp)).background(sample.accent))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(n.label, color = sample.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        SectionTitle("ETC Account")
        if (!Cloud.configured) EmptyNote("Accounts aren't available in this build.")
        else if (session == null) AccountForms(state) { codes = it }
        else {
            val scope = rememberCoroutineScope()
            Text("Signed in as ${session!!.username ?: "—"}" + (session!!.replayId?.let { "  ·  USR#$it" } ?: ""), color = t.ink, fontSize = 15.sp)
            Text("Your library, likes, playlists, history and Blends sync with REPLAY on Android.", color = t.inkSoft, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Sync now", primary = false) { scope.launch { Library.sync() } }
                Pill("Sign out", primary = false) { scope.launch { Account.signOut() } }
            }
        }
        if (codes.isNotEmpty()) RecoveryCodes(codes) { codes = emptyList() }
        SectionTitle("Discord")
        var on by remember { mutableStateOf(DiscordPresence.enabled) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(on, onCheckedChange = { on = it; DiscordPresence.setEnabled(it) }, enabled = BuildConfig.DISCORD_APP_ID.isNotBlank())
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Show what you're listening to on Discord", color = t.ink, fontSize = 14.sp)
                Text(if (BuildConfig.DISCORD_APP_ID.isBlank()) "Not available in this build" else "Uses the Discord app on this PC. Status: $discord", color = t.inkSoft, fontSize = 12.sp)
            }
        }
        if (on) DiscordOptions()
        // REPLAY 2.0: playback, sound, privacy, appearance and downloads, from the Android settings that apply on a PC
        PlaybackSettings(state)
        SectionTitle("Keyboard shortcuts")
        listOf(
            "Space" to "Play / pause", "Ctrl + → / ←" to "Next / previous", "Ctrl + ↑ / ↓" to "Volume", "Ctrl + F" to "Search",
            "Ctrl + L" to "Lyrics", "Ctrl + Q" to "Queue", "Ctrl + S" to "Shuffle", "Ctrl + R" to "Repeat", "Ctrl + B" to "Collapse sidebar", "Esc" to "Close song details or the side panel",
        ).forEach { (k, v) -> Row { Text(k, color = t.ink, fontSize = 13.sp, modifier = Modifier.width(150.dp)); Text(v, color = t.inkSoft, fontSize = 13.sp) } }
        SectionTitle("Updates")
        UpdateSettings()
        SectionTitle("About")
        Text("REPLAY for Windows ${com.etclabs.replay.desktop.data.Updates.installedName} by ETC Labs. Your music. Your moment.", color = t.ink, fontSize = 14.sp)
        Text("Contact: etcofficials28@gmail.com  ·  Instagram @etcofficials", color = t.inkSoft, fontSize = 13.sp)
        Text("Free software under GPL-3.0. REPLAY is built on Mochy Music by realidkroo. Playback uses yt-dlp and FFmpeg; lyrics from LRCLIB. Recommendations use music data from ListenBrainz and MusicBrainz (MetaBrainz, CC0), Deezer and JioSaavn. Search photo: Chureito Pagoda and Mount Fuji by Olivier Bruchez (CC BY-SA 2.0, Wikimedia Commons).", color = t.inkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
internal fun AccountForms(state: AppState, onCodes: (List<String>) -> Unit) {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) } // 0 sign in, 1 create, 2 recover
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Sign in", primary = mode == 0) { mode = 0; message = null }
            Pill("Create account", primary = mode == 1) { mode = 1; message = null }
            Pill("Forgot password", primary = mode == 2) { mode = 2; message = null }
        }
        OutlinedTextField(username, { username = it.take(20) }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { state.typing = it.isFocused })
        if (mode == 2) OutlinedTextField(code, { code = it.take(20) }, label = { Text("Recovery code") }, singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { state.typing = it.isFocused })
        OutlinedTextField(password, { password = it.take(128) }, label = { Text(if (mode == 2) "New password" else "Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().onFocusChanged { state.typing = it.isFocused })
        message?.let { Text(it, color = t.accent, fontSize = 13.sp) }
        Pill(if (busy) "Working…" else listOf("Sign in", "Create account", "Set new password")[mode], enabled = !busy && username.length >= 3 && password.length >= (if (mode == 0) 1 else 8)) {
            busy = true; message = null
            scope.launch {
                runCatching {
                    when (mode) {
                        0 -> Account.signIn(username, password)
                        1 -> onCodes(Account.register(username, password))
                        else -> Account.recover(username, code, password)
                    }
                    Library.sync()
                }.onFailure { message = Account.friendly(it) }
                busy = false
            }
        }
        Text("Passwords need at least 8 characters. Usernames: 3 to 20 letters, numbers, . and _.", color = t.inkSoft, fontSize = 12.sp)
    }
}

@Composable
internal fun RecoveryCodes(codes: List<String>, onSaved: () -> Unit) {
    val t = LocalTokens.current
    Spacer(Modifier.height(12.dp))
    Column(Modifier.width(420.dp).clip(RoundedCornerShape(14.dp)).background(t.card).border(1.dp, t.accent, RoundedCornerShape(14.dp)).padding(16.dp)) {
        Text("Save your recovery codes", color = t.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Each one resets your password once. REPLAY never shows them again.", color = t.inkSoft, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.text.selection.SelectionContainer { Text(codes.joinToString("\n"), color = t.accent, fontSize = 15.sp) }
        Spacer(Modifier.height(8.dp))
        Pill("I've saved them", primary = false, onClick = onSaved)
    }
}

@Composable
fun ContentPadding() = PaddingValues(0.dp)

/** songs kept on this PC for offline listening (Music\\REPLAY); a downloaded song plays from its file */
@Composable
fun DownloadsPage(state: AppState) {
    val songs by com.etclabs.replay.desktop.data.Downloads.songs.collectAsState()
    val busy by com.etclabs.replay.desktop.data.Downloads.busy.collectAsState()
    PageColumn {
        PageTitle("Downloads", "${songs.size} songs on this PC · ${com.etclabs.replay.desktop.data.Downloads.folder.absolutePath}" + if (busy.isNotEmpty()) " · ${busy.size} downloading" else "")
        Spacer(Modifier.height(16.dp))
        if (songs.isEmpty()) EmptyNote("Nothing downloaded yet. Choose Download from a song's menu (right-click a song, or ⋯) to keep it for listening offline.")
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("▶  Play all") { Player.play(songs, 0, "Downloads") }
                Pill("⤨  Shuffle", primary = false) { Player.play(songs.shuffled(), 0, "Downloads") }
            }
            Spacer(Modifier.height(14.dp))
            SongList(songs, "Downloads", asRadio = false)
        }
    }
}

/** Search's photograph, decoded once from REPLAY's own files and kept */
private val searchPhoto: androidx.compose.ui.graphics.ImageBitmap? by lazy {
    runCatching {
        val bytes = object {}.javaClass.getResourceAsStream("/search_fuji.webp")!!.use { it.readBytes() }
        // immutable, so it stays on the graphics card (a mutable picture is uploaded again every frame the petals move)
        org.jetbrains.skia.Image.makeFromEncoded(bytes).let { img -> org.jetbrains.skia.Bitmap.makeFromImage(img).also { img.close(); it.setImmutable() } }.asComposeImageBitmap()
    }.getOrNull()
}

@Composable
private fun SearchPhoto() {
    searchPhoto?.let { androidx.compose.foundation.Image(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(-0.2f, -0.3f), modifier = Modifier.fillMaxSize()) }
}

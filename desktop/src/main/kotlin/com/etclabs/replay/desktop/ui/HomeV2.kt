// HomeV2.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import com.etclabs.replay.design.subtle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Account
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.MixBook
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.design.Art
import com.etclabs.replay.design.ArtCard
import com.etclabs.replay.design.BlossomSky
import com.etclabs.replay.design.GlassIconButton
import com.etclabs.replay.design.GlassSearchBar
import com.etclabs.replay.design.Glyph
import com.etclabs.replay.design.LineIcon
import com.etclabs.replay.design.Look
import com.etclabs.replay.design.MoodChip
import com.etclabs.replay.design.MoodChips
import com.etclabs.replay.design.SceneKind
import com.etclabs.replay.design.ShortcutTile
import com.etclabs.replay.design.SongTile
import com.etclabs.replay.design.artFor
import com.etclabs.replay.design.SectionTitle as DSectionTitle
import com.etclabs.replay.design.ContinueCard as DContinueCard
import com.etclabs.replay.desktop.data.Settings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import kotlinx.coroutines.delay
import com.etclabs.replay.design.SongAtmosphere
import com.etclabs.replay.design.SongColours
import com.etclabs.replay.design.Vista
import com.etclabs.replay.design.SongCard
import com.etclabs.replay.design.SongRowCard
import com.etclabs.replay.design.CoverCard
import com.etclabs.replay.design.MixCover
import com.etclabs.replay.design.ArtistCircle
import com.etclabs.replay.intel.SaavnItem
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.theme.LocalTokens
import com.etclabs.replay.intel.Mood
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import java.time.LocalTime

/**
 * REPLAY 2.0 Home for Windows: the same content and the same shared drawing code as Android, laid out for a desktop
 * window. The atmosphere at the top takes the playing song's colours (its artwork as a soft field, mountains in haze,
 * blossoms out of focus, a few petals); then Suggested for You (individual songs, with New picks), Listen Again, Your
 * Mixes, Browse by Mood, Maybe You Like This, New Releases (real release dates), a row per language the listener
 * plays, Your Favourite Artists, Rediscover, New Artists for You, Recently Played and Your Playlists. Rows with
 * nothing real in them aren't shown.
 *
 * Two ways to play: one song picked plays its own radio; a row's Play all plays that row in order.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomePageV2(state: AppState) {
    val t = LocalTokens.current
    val scope = rememberCoroutineScope()
    val session by Account.session.collectAsState()
    val history by Library.history.collectAsState()
    val playlists by Library.playlists.collectAsState()
    val liked by Library.liked.collectAsState()
    val albums by Library.albums.collectAsState()
    val artists by Library.artists.collectAsState()
    val mixState by MixBook.state.collectAsState()
    val queue by Player.queue.collectAsState()
    val index by Player.index.collectAsState()
    val playing by Player.playing.collectAsState()
    val palette by com.etclabs.replay.desktop.theme.SongColors.palette.collectAsState()
    val current = queue.getOrNull(index)
    val colours = if (current == null) SongColours.Replay else SongColours(palette.primary, palette.secondary, palette.deep).subtle()
    val page by animateColorAsState(colours.page, tween(1_100), label = "homePage")
    val accent by animateColorAsState(colours.accent, tween(1_100), label = "homeAccent")
    val look = Look(accent = accent, ink = Color.White, inkSoft = Color.White.copy(alpha = 0.66f), page = page)
    val hour = LocalTime.now().hour
    val greeting = when (hour) { in 5..11 -> "Good Morning,"; in 12..16 -> "Good Afternoon,"; in 17..21 -> "Good Evening,"; else -> "Good Night," }
    val recent = remember(history) { Library.recentSongs(20) }
    LaunchedEffect(Unit) { delay(1_000); runCatching { MixBook.mixes() } }
    var round by remember { mutableIntStateOf(0) }
    val lib = MixBook.library
    // Home's rows are made in HomeFeed's own scope and kept: leaving Home and coming back shows them at once, and a row
    // half made is never cancelled by a change of page (it used to start over every time Home opened)
    val suggested by HomeFeed.row<List<Song>?>("suggested:$round", null) { lib.suggestions(round).map(MixBook::songOf) }.collectAsState()
    val again by HomeFeed.row<List<Song>?>("again", null) { lib.listenAgain().map(MixBook::songOf) }.collectAsState()
    val maybe by HomeFeed.row<List<Song>?>("maybe:$round", null, startAfterMs = 1_000) { lib.maybeYouLike(round).map(MixBook::songOf) }.collectAsState()
    val releases by HomeFeed.row<List<SaavnItem>>("releases", emptyList()) { lib.newReleases() }.collectAsState()
    val shelves by HomeFeed.row<List<Pair<String, List<SaavnItem>>>>("shelves", emptyList(), startAfterMs = 1_500) {
        lib.languages().take(3).map { it to lib.trending(it).take(20) }.filter { it.second.isNotEmpty() }
    }.collectAsState()
    val gems by HomeFeed.row<List<com.etclabs.replay.intel.Gem>>("gems", emptyList()) { MixBook.gems() }.collectAsState()
    // Trending: what's popular this week in the listener's main language (JioSaavn's own chart)
    val trending by HomeFeed.row<Pair<String, List<SaavnItem>>?>("trending", null, startAfterMs = 2_000) {
        val lang = lib.languages().firstOrNull() ?: "hindi"; (lang to lib.trending(lang).take(20)).takeIf { it.second.isNotEmpty() }
    }.collectAsState()
    // more to explore after Your Playlists: Bollywood, each regional language, new music (one row each, when there's any)
    val explore by HomeFeed.progressive<List<Pair<String, List<SaavnItem>>>>("explore", emptyList(), startAfterMs = 3_000) { show ->
        val mine = runCatching { lib.languages().take(3) }.getOrDefault(emptyList()).toSet()
        val rows = ArrayList<Pair<String, List<SaavnItem>>>()
        if ("hindi" !in mine) runCatching { lib.trending("hindi") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { rows += "Bollywood Hits" to it.take(20) }
        runCatching { com.etclabs.replay.intel.Saavn.newReleases("hindi") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { rows += "New in Bollywood" to it.take(20) }
        for (l in listOf("punjabi", "haryanvi", "bhojpuri", "tamil", "telugu", "marathi", "bengali", "gujarati", "kannada", "malayalam").filter { it !in mine }) {
            runCatching { lib.trending(l) }.getOrNull()?.takeIf { it.size >= 6 }?.let { rows += "Regional · ${com.etclabs.replay.intel.Languages.display(l)}" to it.take(20) }
            show(rows.toList())
        }
        if ("english" !in mine) runCatching { lib.trending("english") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { rows += "Global Hits" to it.take(20) }
        rows.toList()
    }.collectAsState()
    val newArtists by HomeFeed.row<List<Song>>("discover", emptyList(), startAfterMs = 4_000) { MixBook.discover().take(20).map(MixBook::songOf) }.collectAsState()
    var picked by remember { mutableStateOf(MixBook.pickedLanguages) }
    val isNew = history.size < 8
    // the listener's own artists with real pictures (Deezer's) instead of a song cover; popular ones for someone new
    val mineArtists = remember(history.size / 25) {
        history.groupBy { it.song.artist }.filterKeys { it.isNotBlank() && !com.etclabs.replay.intel.Languages.isLabel(it) }
            .entries.sortedByDescending { it.value.size }.take(14).map { it.key }
    }
    val favArtists by HomeFeed.progressive<List<Pair<String, String?>>>("artists:${mineArtists.hashCode()}:$picked", mineArtists.map { it to null }) { show ->
        if (mineArtists.size >= 3) mineArtists.map { it to runCatching { lib.artistPicture(it) }.getOrNull() } else lib.popularArtists()
    }.collectAsState()
    fun openList(title: String, songs: List<Song>) { com.etclabs.replay.desktop.data.Collections.showReady("list:" + title, title, songs); state.go(Page.Mix) }
    fun playOne(s: Song) { if (s.id == current?.id) Player.toggle() else Player.playSongRadio(s) }
    fun playSaavn(r: SaavnItem) { HomeFeed.launch { lib.playable(r)?.let { playOne(MixBook.songOf(it)) } } }
    fun resolveAll(items: List<SaavnItem>, then: (List<Song>) -> Unit) {
        HomeFeed.launch { val songs = coroutineScope { items.take(25).map { async { runCatching { lib.playable(it) }.getOrNull() } }.awaitAll() }.filterNotNull().map(MixBook::songOf); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { then(songs) } }
    }
    // REPLAY 2.0: a lazy list, so only the sections in view are laid out and drawn. As one long scrolling column the
    // whole page (a dozen rows of covers) was drawn again for every frame of the falling petals
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val motion = rememberSceneMotion()
    val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val heroInView by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 360 } }

    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().background(page), state = listState) {
        item("hero") {
            Box(Modifier.fillMaxWidth().height(380.dp).then(motion.stir)) {
                SongAtmosphere(
                    colours, Vista.Home, animate = motion.active && focused && !Settings.getBool("reduceMotion", false) && heroInView,
                    modifier = Modifier.fillMaxSize(), petalFps = 15,
                    artwork = current?.thumbnail?.let { url -> { TinyArtwork(url) } },
                )
                Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 30.dp)) {
                    Text(greeting, color = Color.White.copy(alpha = 0.82f), fontSize = 20.sp)
                    Text(session?.username ?: "Listener", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                    Text(current?.let { "♪  ${it.title} · ${it.artist}" } ?: "Your music. Your moment.", color = Color.White.copy(alpha = 0.72f), fontSize = 15.sp, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    GlassSearchBar("Search for songs, albums, artists…   (Ctrl F)", look, Modifier.widthIn(max = 640.dp), onClick = { state.go(Page.Search); state.focusSearch++ })
                }
            }
        }
        item("top") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    ShortcutTile(Glyph.Heart, "Liked", liked.size.toString(), look, Modifier.weight(1f)) { state.go(Page.Liked) }
                    ShortcutTile(Glyph.Playlist, "Playlists", playlists.size.toString(), look, Modifier.weight(1f)) { state.go(Page.Playlists) }
                    ShortcutTile(Glyph.Disc, "Albums", albums.size.toString(), look, Modifier.weight(1f)) { state.go(Page.Albums) }
                    ShortcutTile(Glyph.Person, "Artists", artists.size.toString(), look, Modifier.weight(1f)) { state.go(Page.Artists) }
                }

                // optional: pick your languages (only while REPLAY is still learning someone's taste; never required)
                if (isNew) {
                    DSectionTitle("Your languages", look, subtitle = "Optional: pick a few and REPLAY starts there. It learns from what you play either way.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 20.dp)) {
                        listOf("punjabi", "hindi", "english", "haryanvi", "bhojpuri", "tamil", "telugu", "marathi", "bengali", "gujarati", "spanish", "korean").forEach { lang ->
                            val on = lang in picked
                            Text(com.etclabs.replay.intel.Languages.display(lang), color = if (on) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) accent else Color.White.copy(alpha = 0.09f)).pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { MixBook.pickedLanguages = if (on) picked - lang else picked + lang; picked = MixBook.pickedLanguages; round++ }.padding(horizontal = 16.dp, vertical = 9.dp))
                        }
                    }
                }

            }
        }
        item("continue") {
            val last = current ?: recent.firstOrNull()
            if (last != null) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                DSectionTitle("Continue Listening", look, onAction = { state.go(Page.Recent) })
                Box(Modifier.padding(horizontal = 20.dp)) { ContinueCardV2(last) }
            }
        }
        item("suggested") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                // 1. Suggested for You: individual songs, three rows across
                DSectionTitle("Suggested for You", look, subtitle = "Songs picked from what you listen to", onRefresh = { round++ },
                    onPlay = suggested?.takeIf { it.isNotEmpty() }?.let { { Player.play(it, 0, "Suggested for You") } }, playLabel = "Play all",
                    onAction = suggested?.let { { openList("Suggested for You", it) } })
                val sug = suggested
                if (sug == null) LoadingRowD(look) else LazyHorizontalGrid(
                    rows = GridCells.Fixed(3), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(200.dp),
                ) {
                    items(sug.size, key = { sug[it].id }) { i ->
                        val s = sug[i]
                        SongRowCard(s.title, s.artist, look, width = 300.dp, current = s.id == current?.id, playing = playing, artwork = { NetImage(s.thumbnail, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { playOne(s) }
                    }
                }

            }
        }
        item("again") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                SongRowD("Listen Again", again, look, current?.id, playing, ::playOne) { openList("Listen Again", it) }

            }
        }
        item("mixes") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                DSectionTitle("Your Mixes", look, onAction = { state.go(Page.Mixes) })
                when (val m = mixState) {
                    MixBook.State.Loading -> LoadingRowD(look, "Making today's mixes…")
                    MixBook.State.Failed -> Box(Modifier.padding(horizontal = 20.dp)) { EmptyNote("Your mixes couldn't be made right now. They'll be tried again next time.") }
                    is MixBook.State.Ready -> LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(m.mixes, key = { it.plan.id }) { mix ->
                            val songs = mix.tracks.map(MixBook::songOf)
                            val covers = mix.tracks.mapNotNull { it.artwork }.distinct().take(4).map { url -> val art: @Composable BoxScope.() -> Unit = { NetImage(url, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }; art }
                            MixCover(mix.plan.title, "${mix.tracks.size} songs · ${if (mix.plan.starter) "a starter" else "updated today"}", look, covers, width = 180.dp,
                                onPlay = { Player.play(songs, 0, mix.plan.title) }) { openList(mix.plan.title, songs) }
                        }
                    }
                }

            }
        }
        item("moods") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                DSectionTitle("Browse by Mood", look)
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(MoodChips, key = { it.label }) { m ->
                        MoodChip(m.glyph, m.label, m.color, look) {
                            val mood = m.mood
                            if (mood == null) state.go(Page.Mixes) else {
                                // made in REPLAY's own scope (see Collections): leaving Home no longer cancels it
                                com.etclabs.replay.desktop.data.Collections.show(com.etclabs.replay.desktop.data.Collections.mood(mood, m.label)); state.go(Page.Mix)
                            }
                        }
                    }
                }

            }
        }
        item("genres") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                DSectionTitle("Browse by Genre", look, subtitle = "About 50 songs each, your languages first")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(HomeGenres, key = { "g" + it.first }) { (g, c) ->
                        Box(Modifier.hoverLift()) {
                            com.etclabs.replay.design.CategoryCover(g, Color(c), width = 200.dp, height = 104.dp) {
                                com.etclabs.replay.desktop.data.Collections.show(com.etclabs.replay.desktop.data.Collections.search("genre:$g", g, "$g songs")); state.go(Page.Mix)
                            }
                        }
                    }
                }
            }
        }
        item("maybe") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                SongRowD("Maybe You Like This", maybe, look, current?.id, playing, ::playOne) { openList("Maybe You Like This", it) }

            }
        }
        item("releases") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                if (releases.isNotEmpty()) {
                    DSectionTitle("New Releases", look, subtitle = "Out in the last few weeks, in your languages", playLabel = "Play all",
                        onPlay = { resolveAll(releases) { Player.play(it, 0, "New Releases") } }, onAction = { resolveAll(releases) { openList("New Releases", it) } })
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(releases, key = { "r" + it.id }) { r ->
                            CoverCard(r.title, listOfNotNull(r.artist.takeIf { it.isNotBlank() }, r.released?.let(::releaseLineD)).joinToString(" · "), look, width = 160.dp,
                                badge = if (r.released?.isAfter(java.time.LocalDate.now().minusDays(8)) == true) "NEW" else null,
                                artwork = { NetImage(r.artwork, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { playSaavn(r) }
                        }
                    }
                }

            }
        }
                shelves.forEach { (lang, list) ->
                item("shelf$lang") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        val title = if (lang == "hindi") "Bollywood & Hindi" else com.etclabs.replay.intel.Languages.display(lang) + " Music"
                        DSectionTitle(title, look, subtitle = "Popular right now, artists you play first", playLabel = "Play all",
                            onPlay = { resolveAll(list) { Player.play(it, 0, title) } }, onAction = { resolveAll(list) { openList(title, it) } })
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(list, key = { "t$lang" + it.id }) { s -> SongCard(s.title, s.artist, look, width = 160.dp, artwork = { NetImage(s.artwork, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { playSaavn(s) } }
                        }
                    }
                }
            }
        item("fav") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                if (favArtists.isNotEmpty()) {
                    DSectionTitle(if (isNew) "Popular Artists" else "Your Favourite Artists", look)
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(favArtists, key = { "a" + it.first }) { (name, art) ->
                            ArtistCircle(name, look, size = 120.dp, artwork = { if (art != null) NetImage(art, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { state.openArtist = name; state.go(Page.Artist) }
                        }
                    }
                }
            }
        }
        item("gems") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                if (gems.isNotEmpty()) {
                    val songs = gems.map { MixBook.songOf(it.track) }
                    DSectionTitle("Rediscover", look, subtitle = "Songs you loved and haven't played in a while", playLabel = "Play all", onPlay = { Player.play(songs, 0, "Rediscover") }, onAction = { openList("Rediscover", songs) })
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        itemsIndexed(gems.take(16), key = { _, g -> g.track.id }) { i, g ->
                            SongCard(g.track.title, g.line, look, width = 160.dp, current = g.track.id == current?.id, playing = playing, artwork = { NetImage(g.track.artwork, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { playOne(songs[i]) }
                        }
                    }
                }
            }
        }
        item("trending") {
            val tr = trending
            if (tr != null) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                val title = "Trending Now · " + com.etclabs.replay.intel.Languages.display(tr.first)
                DSectionTitle(title, look, subtitle = "What's popular this week", playLabel = "Play all",
                    onPlay = { resolveAll(tr.second) { Player.play(it, 0, title) } }, onAction = { resolveAll(tr.second) { openList(title, it) } })
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    itemsIndexed(tr.second, key = { _, s -> "tr" + s.id }) { i, s ->
                        Box(Modifier.hoverLift()) {
                            CoverCardRanked(i + 1, s, look) { playSaavn(s) }
                        }
                    }
                }
            }
        }
        item("newartists") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                SongRowD("Discover New Music", newArtists.takeIf { it.isNotEmpty() }, look, current?.id, playing, ::playOne, hideWhenLoading = true) { openList("New Artists for You", it) }
            }
        }
        item("recent") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                SongRowD("Recently Played", recent.takeIf { it.isNotEmpty() }, look, current?.id, playing, ::playOne, hideWhenLoading = true) { state.go(Page.Recent) }
            }
        }
        item("playlists") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                if (playlists.isNotEmpty()) {
                    DSectionTitle("Your Playlists", look, onAction = { state.go(Page.Playlists) })
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(playlists.take(12)) { p -> CoverCard(p.name, "${p.songs.size} songs", look, width = 160.dp, artwork = { NetImage(p.thumbnail, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { state.openPlaylist = p; state.go(Page.PlaylistDetail) } }
                    }
                }
            }
        }
                explore.forEach { (title, list) ->
                item("ex$title") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        DSectionTitle(title, look, playLabel = "Play all", onPlay = { resolveAll(list) { Player.play(it, 0, title) } }, onAction = { resolveAll(list) { openList(title, it) } })
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(list, key = { "e$title" + it.id }) { s -> SongCard(s.title, s.artist, look, width = 160.dp, artwork = { NetImage(s.artwork, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { playSaavn(s) } }
                        }
                    }
                }
            }
        item("start") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                if (recent.isEmpty() && playlists.isEmpty()) {
                    DSectionTitle("Start here", look)
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        EmptyNote(if (session == null) "Search for any song to start listening. Sign in to your ETC Account in Settings to bring your REPLAY library, likes and Blends from Android." else "Your REPLAY library is empty so far. Search for a song to start; what you play here and on Android shows up on both.")
                    }
                }
                Spacer(Modifier.height(36.dp))
            }
        }
    }
}

/** a row of songs with Play all and See all; soft placeholders while it's made, nothing if it ends up empty */
@Composable
private fun SongRowD(title: String, songs: List<Song>?, look: Look, currentId: String?, playing: Boolean, play: (Song) -> Unit, hideWhenLoading: Boolean = false, onAll: (List<Song>) -> Unit) {
    if (songs != null && songs.isEmpty()) return
    if (songs == null && hideWhenLoading) return
    DSectionTitle(title, look, onPlay = songs?.let { { Player.play(it, 0, title) } }, playLabel = "Play all", onAction = songs?.let { { onAll(it) } })
    if (songs == null) { LoadingRowD(look); return }
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(songs.take(20), key = { "$title" + it.id }) { s ->
            SongCard(s.title, s.artist, look, width = 160.dp, current = s.id == currentId, playing = playing, artwork = { NetImage(s.thumbnail, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }) { play(s) }
        }
    }
}

@Composable
private fun LoadingRowD(look: Look, text: String? = null) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { repeat(5) { Box(Modifier.size(160.dp).clip(RoundedCornerShape(14.dp)).background(look.ink.copy(alpha = 0.06f))) } }
        if (text != null) Text(text, color = look.inkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun releaseLineD(d: java.time.LocalDate): String {
    val days = java.time.temporal.ChronoUnit.DAYS.between(d, java.time.LocalDate.now())
    return when { days <= 0 -> "Today"; days == 1L -> "Yesterday"; days < 7 -> "$days days ago"; else -> d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM")) }
}

/** the Mixes page: Super Mix and the eight mixes, made today; Refresh makes them again */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MixesPage(state: AppState) {
    val scope = rememberCoroutineScope()
    val mixState by MixBook.state.collectAsState()
    LaunchedEffect(Unit) { runCatching { MixBook.mixes() } }
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { PageTitle("Your mixes", "Super Mix and eight mixes made from your listening, new every day") }
            Pill("Refresh", primary = false) { scope.launch { runCatching { MixBook.mixes(refresh = true) } } }
        }
        Spacer(Modifier.height(18.dp))
        when (val m = mixState) {
            MixBook.State.Loading -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = LocalTokens.current.accent) }
            MixBook.State.Failed -> EmptyNote("Your mixes couldn't be made right now. Check your connection and press Refresh.")
            is MixBook.State.Ready -> FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                m.mixes.forEachIndexed { i, mix ->
                    MixTileV2(mix, if (i == 0) 396.dp else 190.dp, onPlay = { Player.play(mix.tracks.map(MixBook::songOf), 0, mix.plan.title) }) {
                        com.etclabs.replay.desktop.data.Collections.showReady("mix:" + mix.plan.id, mix.plan.title, mix.tracks.map(MixBook::songOf)); state.go(Page.Mix)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibTileV2(glyph: String, label: String, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTokens.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val lift by animateFloatAsState(if (hovered) 1f else 0f, tween(160), label = "tileHover")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(64.dp).clip(RoundedCornerShape(16.dp))
            .background(t.card)
            .background(t.accent.copy(alpha = 0.08f + 0.08f * lift))
            .border(1.dp, t.border, RoundedCornerShape(16.dp)).hoverable(hover)
            .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 16.dp),
    ) {
        Text(glyph, color = t.accent, fontSize = 20.sp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, color = t.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("$count", color = t.inkSoft, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ContinueCardV2(song: Song) {
    val t = LocalTokens.current
    val playing by Player.playing.collectAsState()
    val pos by remember { Player.shownPositionMs }.collectAsState(Player.positionMs.value)
    val total = (song.duration * 1000L).coerceAtLeast(1L)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().height(80.dp).clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(t.accent.copy(alpha = 0.16f), t.card))).border(1.dp, t.border, RoundedCornerShape(18.dp))
            .pointerHoverIcon(PointerIcon.Hand).clickable { if (Player.current?.id == song.id) Player.toggle() else Player.playSongRadio(song) }.padding(horizontal = 10.dp),
    ) {
        NetImage(song.thumbnail, Modifier.size(60.dp), RoundedCornerShape(12.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = t.inkSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(t.progressTrack)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((pos.toFloat() / total).coerceIn(0f, 1f)).background(t.accent))
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(42.dp).clip(CircleShape).background(t.elevated)) {
            Text(if (playing) "❚❚" else "▶", color = t.ink, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SectionHeaderV2(title: String, action: String? = null, onAction: (() -> Unit)? = null, onPlay: () -> Unit) {
    val t = LocalTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp)) {
        Text(title, color = t.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        // plays the whole section in its order (one song clicked plays that song's radio instead)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(end = 10.dp).height(30.dp).clip(RoundedCornerShape(15.dp)).background(t.accent)
                .pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onPlay).padding(horizontal = 12.dp),
        ) { Text("▶  Play all", color = Color.Black.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        if (action != null && onAction != null) {
            Text(action, color = t.inkSoft, fontSize = 13.sp, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onAction))
        }
    }
}

@Composable
private fun MixTileV2(mix: com.etclabs.replay.intel.Mix, width: Dp, onPlay: () -> Unit, onOpen: () -> Unit) {
    val t = LocalTokens.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.02f else 1f, tween(160), label = "mixHover")
    val covers = mix.tracks.mapNotNull { it.artwork }.distinct().take(4)
    Column(
        Modifier.width(width).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(18.dp)).background(t.card)
            .border(1.dp, t.border, RoundedCornerShape(18.dp)).hoverable(hover).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onOpen),
    ) {
        Box(Modifier.width(width).height(if (width > 300.dp) 200.dp else width)) {
            if (covers.size >= 4) Column {
                for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) NetImage(covers[r * 2 + c], Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(0.dp)) }
            } else NetImage(covers.firstOrNull(), Modifier.width(width).fillMaxHeight(), RoundedCornerShape(0.dp))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
            Text(mix.plan.title, color = Color.White, fontSize = if (width > 300.dp) 26.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 12.dp, end = 56.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).size(38.dp).clip(CircleShape).background(t.accent).clickable(onClick = onPlay),
            ) { Text("▶", color = Color.Black.copy(alpha = 0.85f), fontSize = 14.sp) }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(mix.plan.description, color = t.inkSoft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (mix.plan.starter) "${mix.tracks.size} songs · a starter, it learns as you listen" else "${mix.tracks.size} songs · updated today", color = t.inkSoft.copy(alpha = 0.75f), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** the genres Home offers (each opens about 50 songs from the catalogue's playlists for it) */
private val HomeGenres = listOf(
    "Bollywood" to 0xFFD96B8C, "Punjabi Pop" to 0xFFD9A24F, "Hip Hop" to 0xFF8C6BD9, "Pop" to 0xFF4F9FD9, "Lo-fi" to 0xFF5FB58C,
    "Rock" to 0xFFD9744F, "Indie" to 0xFFB85FD9, "EDM" to 0xFF4FB5B0, "Ghazal" to 0xFF9A7B5F, "Devotional" to 0xFFC9A227,
)

/** a trending song with its chart place */
@androidx.compose.runtime.Composable
private fun CoverCardRanked(rank: Int, s: SaavnItem, look: Look, onClick: () -> Unit) {
    Box {
        CoverCard(s.title, s.artist, look, width = 160.dp, artwork = { NetImage(s.artwork, Modifier.fillMaxSize(), RoundedCornerShape(0.dp)) }, onClick = onClick)
        Text("$rank", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 10.dp, top = 4.dp))
    }
}

/**
 * Home's rows, made in their own scope and kept for the session: a row is made once (one at a time, cheap rows first, so
 * the PC never makes a dozen at once), shows as soon as it's ready, and is still there when Home opens again. A row that
 * fails is empty rather than broken, and is tried again the next time Home opens.
 */
object HomeFeed {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val rows = HashMap<String, kotlinx.coroutines.flow.MutableStateFlow<Any?>>()
    private val done = HashSet<String>()
    private val running = HashSet<String>()
    private val gate = kotlinx.coroutines.sync.Semaphore(2)

    fun launch(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = scope.launch(block = block)

    fun <T> row(key: String, initial: T, startAfterMs: Long = 0, load: suspend () -> T): kotlinx.coroutines.flow.StateFlow<T> =
        progressive(key, initial, startAfterMs) { load() }

    @Suppress("UNCHECKED_CAST")
    fun <T> progressive(key: String, initial: T, startAfterMs: Long = 0, load: suspend (show: (T) -> Unit) -> T): kotlinx.coroutines.flow.StateFlow<T> {
        val flow = synchronized(this) { rows.getOrPut(key) { kotlinx.coroutines.flow.MutableStateFlow(initial) } }
        synchronized(this) {
            if (key !in done && running.add(key)) scope.launch {
                try {
                    if (startAfterMs > 0) kotlinx.coroutines.delay(startAfterMs)
                    val v = gate.withPermit { runCatching { load { flow.value = it } }.onFailure { println("REPLAY-home: $key failed: $it") }.getOrNull() }
                    if (v != null) { flow.value = v; synchronized(this@HomeFeed) { done += key } }
                    else if (flow.value == null) flow.value = emptyList<Any>()
                } finally { synchronized(this@HomeFeed) { running -= key } }
            }
        }
        return flow as kotlinx.coroutines.flow.StateFlow<T>
    }
}

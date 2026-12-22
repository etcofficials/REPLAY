// Shell.kt
// REPLAY for Windows (ETC Labs). The window's layout: collapsible sidebar, the page in the middle, an optional right
// panel (queue or lyrics), and the player bar along the bottom.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Playlist
import com.etclabs.replay.desktop.theme.LocalTokens
import com.etclabs.replay.desktop.theme.ThemeName

enum class Page(val label: String, val glyph: String) {
    Home("Home", "⌂"), Search("Search", "⌕"), Library("Your Library", "▤"), Liked("Liked Songs", "♥"),
    Playlists("Playlists", "≡"), Albums("Albums", "◉"), Artists("Artists", "☺"), Recent("Recently Played", "↺"),
    Downloads("Downloads", "↓"), Blend("Blend", "◐"), ListenTogether("Listen Together", "⇄"), Profile("Profile", "◎"), Settings("Settings", "⚙"), Mixes("Your Mixes", "✦"), NowPlaying("Now Playing", "♫"),
    PlaylistDetail("Playlist", "≡"), BlendDetail("Blend", "◐"), Mix("Mix", "♪"), Recap("December Recap", "★"),
    Artist("Artist", "☺"), Album("Album", "◉"), Song("Song", "♪"), Lyrics("Lyrics", "❝")
}

enum class Panel { Queue, Lyrics }

class AppState {
    var page by mutableStateOf(Page.Home)
    var sidebarCollapsed by mutableStateOf(false)
    var panel by mutableStateOf<Panel?>(null)
    var typing by mutableStateOf(false)
    var focusSearch by mutableIntStateOf(0)
    var openPlaylist by mutableStateOf<Playlist?>(null)
    var openBlendId by mutableStateOf<String?>(null)
    var onTheme: (ThemeName) -> Unit = {}
    /** recovery codes from a new account, shown until the person says they've saved them (registering signs in at once) */
    var pendingCodes by mutableStateOf<List<String>>(emptyList())
    /** chose "Continue without an account" on the welcome screen in this run */
    var guestChosen by mutableStateOf(false)
    /** a search to run as soon as the Search page opens (a saved album or artist was clicked) */
    var pendingSearch by mutableStateOf<String?>(null)
    var openArtist by mutableStateOf<String?>(null)
    var openAlbumId by mutableStateOf<String?>(null)
    var openAlbumQuery by mutableStateOf<String?>(null)
    private val back = ArrayDeque<Page>()

    fun go(p: Page) {
        if (p != page) back.addLast(page)
        if (back.size > 30) back.removeFirst()
        page = p
    }
    fun goBack() { back.removeLastOrNull()?.let { page = it } }
    val canGoBack: Boolean get() = back.isNotEmpty()
    fun togglePanel(p: Panel) { panel = if (panel == p) null else p }
}

@Composable
fun AppShell(state: AppState) {
    val t = LocalTokens.current
    // a song's page opens from anywhere (a title, a menu, the player): SongDetails says which song
    val songOpen = SongDetails.song
    androidx.compose.runtime.LaunchedEffect(songOpen) { if (songOpen != null && state.page != Page.Song) state.go(Page.Song) }
    androidx.compose.runtime.LaunchedEffect(state.page) { if (state.page != Page.Song) SongDetails.song = null }
    Column(Modifier.fillMaxSize().background(t.background)) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Sidebar(state)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // REPLAY 2.0: the mix, mood and Now Playing pages sit on the playing song's living colours (Home and Search
                // have their own painted scenes in those colours, so they don't need it)
                if (state.page == Page.Mix || state.page == Page.Mixes || state.page == Page.NowPlaying) {
                    com.etclabs.replay.desktop.theme.SongAmbience(Modifier.matchParentSize())
                }
                // pages change with a short fade and a slight rise (no slide across the whole window)
                AnimatedContent(
                    state.page,
                    transitionSpec = { (fadeIn(tween(220)) + androidx.compose.animation.slideInVertically(tween(260)) { it / 40 }) togetherWith fadeOut(tween(120)) },
                    label = "page",
                ) { page ->
                    when (page) {
                        Page.Home -> HomePageV2(state)
                        Page.Mixes -> MixesPage(state)
                        Page.NowPlaying -> NowPlayingPage(state)
                        Page.Search -> SearchPage(state)
                        Page.Library -> LibraryPage(state)
                        Page.Liked -> LikedPage(state)
                        Page.Playlists -> PlaylistsPage(state)
                        Page.PlaylistDetail -> PlaylistDetailPage(state)
                        Page.Albums -> SavedPage("Albums", albums = true, state = state)
                        Page.Artists -> SavedPage("Artists", albums = false, state = state)
                        Page.Recent -> RecentPage()
                        Page.Downloads -> DownloadsPage(state)
                        Page.Artist -> ArtistPage(state)
                        Page.Album -> AlbumPage(state)
                        Page.ListenTogether -> ListenPage(state)
                        Page.Blend -> BlendHomePage(state)
                        Page.BlendDetail -> BlendDetailPage(state)
                        Page.Mix -> MixPage(state)
                        Page.Recap -> RecapPage(state)
                        Page.Profile -> ProfilePage(state)
                        Page.Settings -> SettingsPage(state)
                        Page.Song -> SongPage(state)
                        Page.Lyrics -> LyricsPage(state)
                    }
                }
            }
            AnimatedVisibility(state.panel != null, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()) {
                RightPanel(state)
            }
        }
        PlayerBar(state)
    }
    PlaylistDialogs(state)
}

@Composable
private fun Sidebar(state: AppState) {
    val t = LocalTokens.current
    val width by animateDpAsState(if (state.sidebarCollapsed) 72.dp else 236.dp, tween(220), label = "sidebar")
    // the sidebar takes a faint glow of the playing song's colour at the top, over the theme's own navigation colour
    Column(
        Modifier.width(width).fillMaxHeight()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(t.navigation, t.accent, 0.10f), t.navigation, t.navigation)))
            .padding(vertical = 16.dp, horizontal = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 18.dp)) {
            if (state.sidebarCollapsed) Text("▷", color = t.accent, fontSize = 22.sp)
            else Column {
                Wordmark(17.dp)
                Text("BY ETC LABS", color = t.inkSoft, fontSize = 9.sp, letterSpacing = 3.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.weight(1f))
            if (!state.sidebarCollapsed) IconButtonText("«", "Collapse sidebar (Ctrl+B)", size = 28.dp) { state.sidebarCollapsed = true }
        }
        if (state.sidebarCollapsed) IconButtonText("»", "Expand sidebar (Ctrl+B)", size = 36.dp) { state.sidebarCollapsed = false }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            listOf(Page.Home, Page.Search, Page.Library, Page.NowPlaying).forEach { NavItem(it, state) }
            GroupLabel("YOUR MUSIC", state)
            listOf(Page.Mixes, Page.Liked, Page.Playlists, Page.Albums, Page.Artists, Page.Recent, Page.Downloads).forEach { NavItem(it, state) }
            GroupLabel("TOGETHER", state)
            listOf(Page.Blend, Page.ListenTogether).forEach { NavItem(it, state) }
        }
        Divider()
        listOf(Page.Profile, Page.Settings).forEach { NavItem(it, state) }
    }
}

@Composable
private fun GroupLabel(text: String, state: AppState) {
    val t = LocalTokens.current
    if (state.sidebarCollapsed) { Divider(); return }
    Text(text, color = t.inkSoft.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, modifier = Modifier.padding(start = 14.dp, top = 18.dp, bottom = 6.dp))
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 8.dp).height(1.dp).background(LocalTokens.current.border))
}

@Composable
private fun navFill(on: Boolean, hovered: Boolean): Color {
    val t = LocalTokens.current
    val c by androidx.compose.animation.animateColorAsState(
        when { on -> t.accent.copy(alpha = 0.16f); hovered -> t.control; else -> Color.Transparent }, androidx.compose.animation.core.tween(240), label = "navFill",
    )
    return c
}

@Composable
private fun NavItem(p: Page, state: AppState) {
    val t = LocalTokens.current
    val on = state.page == p || (p == Page.Blend && state.page == Page.BlendDetail) || (p == Page.Playlists && state.page == Page.PlaylistDetail)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val item = @Composable {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(10.dp))
                // REPLAY 2.0: the lit item sits on a soft pill of the song's colour, easing in like Android's bottom bar
                .background(navFill(on, hovered))
                .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).clickable { state.go(p) }.padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            // a short bar of the accent marks the page you're on, growing in as it's chosen
            val bar by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(260), label = "navBar")
            Box(Modifier.width(3.dp).height((18 * bar).dp).clip(RoundedCornerShape(2.dp)).background(t.accent))
            Spacer(Modifier.width(9.dp))
            val tint = if (on) t.accent else t.inkSoft
            val icon = ReplayIcons.forGlyph(p.glyph)
            if (icon != null) Box(Modifier.width(26.dp)) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp)) }
            else Text(p.glyph, color = tint, fontSize = 16.sp, modifier = Modifier.width(26.dp))
            if (!state.sidebarCollapsed) Text(p.label, color = if (on) t.ink else t.inkSoft, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
    if (state.sidebarCollapsed) Tip(p.label) { item() } else item()
}

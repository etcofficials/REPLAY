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
    Downloads("Downloads", "↓"), Blend("Blend", "◐"), ListenTogether("Listen Together", "⇄"), Profile("Profile", "◎"), Settings("Settings", "⚙"),
    PlaylistDetail("Playlist", "≡"), BlendDetail("Blend", "◐"), Mix("Mix", "♪"), Recap("December Recap", "★")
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
    var mixTitle by mutableStateOf("")
    var mixSongs by mutableStateOf<List<com.etclabs.replay.desktop.data.Song>>(emptyList())
    var onTheme: (ThemeName) -> Unit = {}
    /** recovery codes from a new account, shown until the person says they've saved them (registering signs in at once) */
    var pendingCodes by mutableStateOf<List<String>>(emptyList())
    /** chose "Continue without an account" on the welcome screen in this run */
    var guestChosen by mutableStateOf(false)
    /** a search to run as soon as the Search page opens (a saved album or artist was clicked) */
    var pendingSearch by mutableStateOf<String?>(null)
    private val back = ArrayDeque<Page>()

    fun go(p: Page) {
        if (p != page) back.addLast(page)
        if (back.size > 30) back.removeFirst()
        page = p
    }
    fun goBack() { back.removeLastOrNull()?.let { page = it } }
    fun togglePanel(p: Panel) { panel = if (panel == p) null else p }
}

@Composable
fun AppShell(state: AppState) {
    val t = LocalTokens.current
    Column(Modifier.fillMaxSize().background(t.background)) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Sidebar(state)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(state.page, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, label = "page") { page ->
                    when (page) {
                        Page.Home -> HomePage(state)
                        Page.Search -> SearchPage(state)
                        Page.Library -> LibraryPage(state)
                        Page.Liked -> LikedPage(state)
                        Page.Playlists -> PlaylistsPage(state)
                        Page.PlaylistDetail -> PlaylistDetailPage(state)
                        Page.Albums -> SavedPage("Albums", albums = true, state = state)
                        Page.Artists -> SavedPage("Artists", albums = false, state = state)
                        Page.Recent -> RecentPage()
                        Page.Downloads -> NotYetPage("Downloads", "Downloading for offline listening isn't in REPLAY for Windows yet. Songs stream while you listen; on Android, downloads work as before.")
                        Page.ListenTogether -> ListenPage(state)
                        Page.Blend -> BlendHomePage(state)
                        Page.BlendDetail -> BlendDetailPage(state)
                        Page.Mix -> MixPage(state)
                        Page.Recap -> RecapPage(state)
                        Page.Profile -> ProfilePage(state)
                        Page.Settings -> SettingsPage(state)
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
    Column(Modifier.width(width).fillMaxHeight().background(t.navigation).padding(vertical = 16.dp, horizontal = 10.dp)) {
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
            listOf(Page.Home, Page.Search, Page.Library).forEach { NavItem(it, state) }
            Divider()
            listOf(Page.Liked, Page.Playlists, Page.Albums, Page.Artists, Page.Recent, Page.Downloads).forEach { NavItem(it, state) }
            Divider()
            listOf(Page.Blend, Page.ListenTogether).forEach { NavItem(it, state) }
        }
        Divider()
        listOf(Page.Profile, Page.Settings).forEach { NavItem(it, state) }
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 8.dp).height(1.dp).background(LocalTokens.current.border))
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
                .background(if (on) t.elevated else if (hovered) t.control else Color.Transparent)
                .hoverable(hover).pointerHoverIcon(PointerIcon.Hand).clickable { state.go(p) }.padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            val tint = if (on) t.accent else t.inkSoft
            val icon = ReplayIcons.forGlyph(p.glyph)
            if (icon != null) Box(Modifier.width(26.dp)) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp)) }
            else Text(p.glyph, color = tint, fontSize = 16.sp, modifier = Modifier.width(26.dp))
            if (!state.sidebarCollapsed) Text(p.label, color = if (on) t.ink else t.inkSoft, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
    if (state.sidebarCollapsed) Tip(p.label) { item() } else item()
}

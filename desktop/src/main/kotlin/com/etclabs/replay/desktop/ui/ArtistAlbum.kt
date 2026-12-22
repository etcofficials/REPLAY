// ArtistAlbum.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.media.Search
import com.etclabs.replay.desktop.media.Tools
import com.etclabs.replay.desktop.theme.LocalTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** an album from the catalogue: its name, artist, cover and songs in the album's order */
data class CatalogAlbum(val id: String, val title: String, val artist: String, val artwork: String?, val songs: List<Song>)

/** the catalogue's albums and artists, read through yt-dlp from YouTube Music (the catalogue REPLAY for Android uses) */
object Catalog {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, CatalogAlbum>()

    /** one album by its catalogue id ("MPREb_…"), with its songs in order */
    suspend fun album(id: String): CatalogAlbum? = cache[id] ?: withContext(Dispatchers.IO) {
        val yt = Tools.ytDlp ?: return@withContext null
        val raw = Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "--playlist-end", "60", "https://music.youtube.com/browse/$id", timeoutSec = 60) ?: return@withContext null
        runCatching {
            val o = JSONObject(raw)
            val songs = Search.entries(raw)
            val thumbs = o.optJSONArray("thumbnails")
            val art = songs.firstOrNull()?.thumbnail ?: thumbs?.optJSONObject((thumbs.length() - 1).coerceAtLeast(0))?.optString("url")?.takeIf { it.isNotBlank() }
            CatalogAlbum(id, o.optString("title").removePrefix("Album - ").removePrefix("Single - ").removePrefix("EP - "), songs.firstOrNull()?.artist.orEmpty(), art, songs)
        }.getOrNull()?.takeIf { it.songs.isNotEmpty() }?.also { cache[id] = it }
    }

    /** the albums the catalogue finds for [query] (an artist's name, or an album and its artist), at most [max] */
    suspend fun albums(query: String, max: Int = 6): List<CatalogAlbum> = withContext(Dispatchers.IO) {
        val yt = Tools.ytDlp ?: return@withContext emptyList()
        val q = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val raw = Tools.run(yt, "--flat-playlist", "-J", "--no-warnings", "--playlist-end", "$max", "https://music.youtube.com/search?q=$q#albums", timeoutSec = 45) ?: return@withContext emptyList()
        val ids = runCatching {
            val a = JSONObject(raw).optJSONArray("entries")
            (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it)?.optString("id")?.takeIf { id -> id.startsWith("MPREb") } }
        }.getOrDefault(emptyList()).take(max)
        coroutineScope { ids.map { id -> async { album(id) } }.awaitAll() }.filterNotNull()
    }
}

/**
 * An album page: the cover, name and artist, Play (the album in its order) and Shuffle, and its songs; one song picked
 * on its own plays first and then its own radio, the same as on Android.
 */
@Composable
fun AlbumPage(state: AppState) {
    val t = LocalTokens.current
    val id = state.openAlbumId
    val query = state.openAlbumQuery
    val album by produceState<CatalogAlbum?>(null, id, query) {
        value = when {
            id != null -> Catalog.album(id)
            query != null -> Catalog.albums(query, 1).firstOrNull()
            else -> null
        }
    }
    PageColumn {
        val a = album
        if (a == null) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = t.accent) }
            return@PageColumn
        }
        Row(verticalAlignment = Alignment.Bottom) {
            NetImage(a.artwork, Modifier.size(200.dp), RoundedCornerShape(20.dp))
            Spacer(Modifier.width(24.dp))
            Column {
                Text("Album", color = t.inkSoft, fontSize = 13.sp)
                Text(a.title, color = t.ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("${a.artist} · ${a.songs.size} songs", color = t.inkSoft, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("▶  Play") { Player.play(a.songs, 0, a.title) }
                    Pill("⤨  Shuffle", primary = false) { Player.play(a.songs.shuffled(), 0, a.title) }
                    if (a.artist.isNotBlank()) Pill("Artist", primary = false) { state.openArtist = a.artist; state.go(Page.Artist) }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        SongList(a.songs, a.title, asRadio = true)
    }
}

/**
 * An artist page: their top songs (Play plays them in order, a song picked plays its radio), their albums, and the
 * artist's radio. Made from the catalogue's own search for the artist, keeping only songs credited to them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistPage(state: AppState) {
    val t = LocalTokens.current
    val name = state.openArtist.orEmpty()
    val songs by produceState<List<Song>?>(null, name) {
        value = runCatching { Search.songs(name) }.getOrDefault(emptyList()).filter { s -> s.artists.any { it.second.contains(name, ignoreCase = true) || name.contains(it.second, ignoreCase = true) } }
    }
    val albums by produceState<List<CatalogAlbum>?>(null, name) {
        value = runCatching { Catalog.albums(name, 8) }.getOrDefault(emptyList())
            .filter { a -> a.artist.contains(name, ignoreCase = true) || name.contains(a.artist, ignoreCase = true) || a.songs.any { s -> s.artist.contains(name, ignoreCase = true) } }
    }
    PageColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NetImage(songs?.firstOrNull()?.thumbnail, Modifier.size(140.dp), RoundedCornerShape(70.dp))
            Spacer(Modifier.width(24.dp))
            Column {
                Text("Artist", color = t.inkSoft, fontSize = 13.sp)
                Text(name, color = t.ink, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                val top = songs.orEmpty()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("▶  Play") { if (top.isNotEmpty()) Player.play(top, 0, name) }
                    Pill("⤨  Shuffle", primary = false) { if (top.isNotEmpty()) Player.play(top.shuffled(), 0, name) }
                    Pill("Artist radio", primary = false) { top.firstOrNull()?.let { Player.playSongRadio(it) } }
                }
            }
        }
        SectionTitle("Top songs")
        when (val s = songs) {
            null -> CircularProgressIndicator(color = t.accent)
            else -> if (s.isEmpty()) EmptyNote("No songs by $name were found.") else SongList(s.take(15), name, asRadio = true)
        }
        SectionTitle("Albums")
        when (val a = albums) {
            null -> CircularProgressIndicator(color = t.accent)
            else -> if (a.isEmpty()) EmptyNote("No albums found.") else FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                a.forEach { al -> TileCard(al.title, "${al.songs.size} songs", al.artwork) { state.openAlbumId = al.id; state.openAlbumQuery = null; state.go(Page.Album) } }
            }
        }
    }
}

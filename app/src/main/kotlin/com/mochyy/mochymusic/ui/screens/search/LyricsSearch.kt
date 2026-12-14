// LyricsSearch.kt
// ETC Labs: the Lyrics filter on REPLAY's search results.

package com.mochyy.mochymusic.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** a song whose lyrics contain the words searched for, as LRCLIB has it, with the matching line */
@Immutable
data class LyricsMatch(val track: String, val artist: String, val album: String?, val durationSec: Int?, val line: String?, val synced: Boolean)

/** what the Lyrics filter shows: still looking, LRCLIB couldn't be reached, or the matches (maybe none) */
sealed interface LyricsResults {
    data object Loading : LyricsResults
    data object Failed : LyricsResults
    data class Ready(val matches: List<LyricsMatch>) : LyricsResults
}

/**
 * Searching lyrics by their words, through LRCLIB's public search (the same lyrics service REPLAY for Windows uses; no
 * key, nothing about the listener is sent but the words). Results are kept for the session, so switching filters back
 * and forth never asks twice for the same words.
 */
object LyricsSearch {
    private val cache = HashMap<String, List<LyricsMatch>>()

    suspend fun search(words: String): List<LyricsMatch>? = withContext(Dispatchers.IO) {
        val key = words.trim().lowercase()
        if (key.isEmpty()) return@withContext emptyList()
        cache[key]?.let { return@withContext it }
        runCatching {
            val url = URL("https://lrclib.net/api/search?q=" + URLEncoder.encode(words.trim(), "UTF-8"))
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", "REPLAY for Android (https://github.com/etcofficials/REPLAY)")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        }.getOrNull()?.let { body ->
            val wanted = key.split(Regex("\\s+")).filter { it.length > 1 }
            val array = JSONArray(body)
            (0 until array.length()).map { array.getJSONObject(it) }.map { o ->
                val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                LyricsMatch(
                    track = o.optString("trackName"),
                    artist = o.optString("artistName"),
                    album = o.optString("albumName").takeIf { it.isNotBlank() && it != "null" },
                    durationSec = o.optDouble("duration").takeIf { !it.isNaN() && it > 0 }?.toInt(),
                    // the line that holds most of the searched words, so the result shows why it matched
                    line = plain?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
                        ?.maxByOrNull { line -> wanted.count { line.lowercase().contains(it) } }
                        ?.takeIf { line -> wanted.any { line.lowercase().contains(it) } },
                    synced = o.optString("syncedLyrics").let { it.isNotBlank() && it != "null" },
                )
            }.filter { it.track.isNotBlank() }.distinctBy { (it.track + "|" + it.artist).lowercase() }.take(25).also { cache[key] = it }
        }
    }
}

/** the Lyrics filter's rows: each match's title, artist and the line its words are in; a tap looks the song up */
fun LazyListScope.lyricsResultItems(results: LyricsResults, onPick: (LyricsMatch) -> Unit) {
    item(key = "lyrics_note") {
        Text(
            stringResource(R.string.search_lyrics_note), color = SearchColors.Secondary, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = SearchHorizontalPadding, vertical = 8.dp),
        )
    }
    when (results) {
        LyricsResults.Loading -> item(key = "lyrics_loading") {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { SearchLoadingDots() }
        }
        LyricsResults.Failed -> item(key = "lyrics_failed") {
            Text(stringResource(R.string.search_lyrics_failed), color = SearchColors.Secondary, fontSize = 15.sp, modifier = Modifier.padding(SearchHorizontalPadding))
        }
        is LyricsResults.Ready -> if (results.matches.isEmpty()) {
            item(key = "lyrics_none") {
                Text(stringResource(R.string.search_lyrics_none), color = SearchColors.Secondary, fontSize = 15.sp, modifier = Modifier.padding(SearchHorizontalPadding))
            }
        } else {
            items(results.matches, key = { "lyr" + it.track + "|" + it.artist }) { match -> LyricsRow(match) { onPick(match) } }
        }
    }
}

@Composable
private fun LyricsRow(match: LyricsMatch, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SearchHorizontalPadding, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SearchColors.Tile)
            .border(1.dp, SearchColors.Edge.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Icon(painterResource(R.drawable.lyrics), null, tint = SearchColors.Accent, modifier = Modifier.size(22.dp).padding(top = 2.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(match.track, color = SearchColors.Primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(match.artist, match.durationSec?.let { "%d:%02d".format(it / 60, it % 60) }).joinToString("  •  "),
                color = SearchColors.Secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            match.line?.let {
                Text("“$it”", color = SearchColors.Primary.copy(alpha = 0.85f), fontSize = 14.sp, fontStyle = FontStyle.Italic, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

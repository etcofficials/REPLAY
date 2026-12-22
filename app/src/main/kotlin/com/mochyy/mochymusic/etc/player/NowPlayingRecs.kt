// NowPlayingRecs.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.player

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.intel.ReplayMixes
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.PlayerConnection
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface NowPlayingEntryPoint {
    fun mixes(): ReplayMixes
    fun mixBook(): com.mochyy.mochymusic.etc.intel.ReplayMixBook
    fun database(): MusicDatabase
    fun syncUtils(): com.mochyy.mochymusic.utils.SyncUtils
}

/** what the "recommended for this song" section holds */
internal sealed interface RecState {
    data object Idle : RecState
    data object Loading : RecState
    data object Empty : RecState
    data class Ready(val items: List<MediaItem>) : RecState
}

/**
 * The recommendations for [seed], looked up only while [active] (the queue panel is open) and again only when the song
 * changes: ReplayMixes.related caches per song, so reopening the panel costs nothing and nothing runs in the background.
 */
@Composable
internal fun rememberRecommendations(seed: MediaItem?, active: Boolean): State<RecState> {
    val context = LocalContext.current
    val entry = remember(context) { EntryPointAccessors.fromApplication(context.applicationContext, NowPlayingEntryPoint::class.java) }
    val connection = com.mochyy.mochymusic.LocalPlayerConnection.current
    return produceState<RecState>(RecState.Idle, seed?.mediaId, active) {
        if (!active || seed == null) {
            value = RecState.Idle
            return@produceState
        }
        if (value !is RecState.Ready) value = RecState.Loading
        val queued = connection?.player?.let { p -> (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId }.toSet() }.orEmpty()
        // REPLAY's shared song radio for this song (its language, the listener's taste, no repeats); the older lookup
        // only if that finds nothing. A failure is logged, and shows as "nothing to recommend", never a spinner that stays
        val items = runCatching {
            val meta = seed.metadata ?: error("no song details")
            val first = com.mochyy.mochymusic.backend.CatalogBackend.next(com.mochyy.mochymusic.module.catalog.WatchEndpoint(videoId = seed.mediaId, playlistId = "RDAMVM" + seed.mediaId))
                .getOrNull()?.items.orEmpty().filterIsInstance<com.mochyy.mochymusic.module.catalog.SongItem>().map { it.toMediaItem() }
            entry.mixBook().songRadio(meta, first).filter { it.mediaId !in queued && it.mediaId != seed.mediaId }.take(20)
        }.onFailure { android.util.Log.w("REPLAY-intel", "song page recommendations failed", it) }.getOrDefault(emptyList())
            .ifEmpty { runCatching { entry.mixes().related(seed, queued) }.getOrDefault(emptyList()) }
        value = if (items.isEmpty()) RecState.Empty else RecState.Ready(items)
    }
}

/**
 * The section as one block placed right under the song playing (the queue after it can run to dozens of songs, so a
 * section at the end of the list was never reached): a header, then a sideways row of cards. Nothing at all until the
 * panel is open.
 */
internal fun LazyListScope.recommendationItems(
    state: RecState,
    connection: PlayerConnection?,
    ink: Color,
    inkSoft: Color,
    accent: Color,
    likedIds: Set<String>,
    queuedIds: Set<String>,
    onLike: (MediaItem) -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    if (state is RecState.Idle) return
    item(key = "rec_block") {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp)) {
            Text(
                stringResource(R.string.etc_np_recs_title),
                color = ink,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
            )
            when (state) {
                RecState.Loading -> Text(stringResource(R.string.etc_np_recs_loading), color = inkSoft, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(start = 8.dp))
                RecState.Empty -> Text(stringResource(R.string.etc_np_recs_empty), color = inkSoft, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(start = 8.dp))
                is RecState.Ready -> {
                    val shown = state.items.filter { it.mediaId !in queuedIds }
                    if (shown.isEmpty()) {
                        Text(stringResource(R.string.etc_np_recs_empty), color = inkSoft, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(start = 8.dp))
                    } else {
                        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(shown, key = { "rec_" + it.mediaId }) { item ->
                                RecCard(item, connection, ink, inkSoft, accent, item.mediaId in likedIds, onLike, onOpenArtist)
                            }
                        }
                    }
                }
                RecState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun RecCard(
    item: MediaItem,
    connection: PlayerConnection?,
    ink: Color,
    inkSoft: Color,
    accent: Color,
    liked: Boolean,
    onLike: (MediaItem) -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    val context = LocalContext.current
    val artistId = item.metadata?.artists?.firstOrNull()?.id
    val queued = stringResource(R.string.etc_np_recs_queued)
    // played now: it goes right after the song playing and skips to it, so what was queued by hand stays in order behind it
    val playNow = { connection?.let { it.playNext(item); it.seekToNext() }; Unit }
    Column(Modifier.width(132.dp)) {
        AsyncImage(
            model = item.mediaMetadata.artworkUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(132.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).clickable { playNow() },
        )
        Text(
            item.mediaMetadata.title?.toString().orEmpty(), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium), modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            item.mediaMetadata.artist?.toString().orEmpty(), color = inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = 12.sp),
            modifier = if (artistId != null) Modifier.clickable { onOpenArtist(artistId) } else Modifier,
        )
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            RecIcon(if (liked) R.drawable.favorite else R.drawable.favorite_border, if (liked) accent else inkSoft) { onLike(item) }
            RecIcon(R.drawable.playlist_add, inkSoft) {
                connection?.addToQueue(item)
                Toast.makeText(context, queued, Toast.LENGTH_SHORT).show()
            }
            RecIcon(R.drawable.play, accent) { playNow() }
        }
    }
}

@Composable
private fun RecIcon(icon: Int, tint: Color, onClick: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)) {
        Image(painter = painterResource(icon), contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(20.dp))
    }
}

/** the ids of the liked songs and the like action, the same one Home uses (the song joins the library, then syncs) */
@Composable
internal fun rememberLikes(): Pair<State<Set<String>>, (MediaItem) -> Unit> {
    val context = LocalContext.current
    val entry = remember(context) { EntryPointAccessors.fromApplication(context.applicationContext, NowPlayingEntryPoint::class.java) }
    val scope = rememberCoroutineScope()
    val liked = remember(entry) { entry.database().likedSongIdsSince(0L).map { it.toSet() } }.collectAsState(emptySet())
    val toggle: (MediaItem) -> Unit = remember(entry) {
        { item ->
            val metadata = item.metadata
            if (metadata != null) scope.launch(Dispatchers.IO) {
                entry.database().transaction {
                    val existing = getSongByIdBlocking(metadata.id)
                    val song = if (existing == null) {
                        insert(metadata, com.mochyy.mochymusic.db.entities.SongEntity::toggleLike)
                        metadata.toSongEntity().toggleLike()
                    } else {
                        existing.song.toggleLike().also { update(it) }
                    }
                    entry.syncUtils().likeSong(song)
                }
            }
        }
    }
    return liked to toggle
}

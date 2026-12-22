// Experience.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.
//
// The parts the Song, Lyrics and Now Playing pages share: the playing song's cover as a soft backdrop (blurred once,
// small, cached), a gentle lift for cards under the pointer, a song's full lyrics and its extra facts.

package com.etclabs.replay.desktop.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.etclabs.replay.desktop.data.Cloud
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.media.LyricLine
import com.etclabs.replay.desktop.media.Lyrics
import com.etclabs.replay.desktop.media.Tools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * Covers made into soft backdrops: the cover shrunk to 64 px and blurred once by Skia, kept for the last 8 songs.
 * Drawn stretched over a page it reads as a deep blur that costs nothing per frame (no live blur anywhere).
 */
object CoverArt {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 8
    }

    suspend fun blurred(url: String): ImageBitmap? {
        synchronized(cache) { cache[url] }?.let { return it }
        val full = Images.load(url) ?: return null
        val made = withContext(Dispatchers.Default) {
            runCatching {
                val small = Images.shrink(full, 64)
                val w = small.width; val h = small.height
                val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(w, h)
                val paint = org.jetbrains.skia.Paint().apply {
                    imageFilter = org.jetbrains.skia.ImageFilter.makeBlur(5f, 5f, org.jetbrains.skia.FilterTileMode.CLAMP)
                }
                surface.canvas.drawImage(org.jetbrains.skia.Image.makeFromBitmap(small.asSkiaBitmap()), 0f, 0f, paint)
                val bmp = org.jetbrains.skia.Bitmap()
                bmp.allocN32Pixels(w, h)
                surface.readPixels(bmp, 0, 0)
                surface.close()
                // immutable, so it stays on the graphics card instead of being uploaded for every frame
                bmp.setImmutable()
                bmp.asComposeImageBitmap()
            }.getOrNull()
        } ?: return null
        synchronized(cache) { cache[url] = made }
        return made
    }
}

/**
 * The song's cover as the page's backdrop: blurred, enlarged a little, faded under a veil of the page colour so text
 * stays readable, and cross-faded when the song changes. Still once it has faded in.
 */
@Composable
fun CoverBackdrop(url: String?, page: Color, modifier: Modifier = Modifier, strength: Float = 0.6f) {
    val blurred by produceState<ImageBitmap?>(null, url) { value = url?.let { CoverArt.blurred(it) } }
    // clipped: the cover is drawn a little enlarged, and must never spill over the sidebar or the player bar
    Box(modifier.clipToBounds().background(page)) {
        Crossfade(blurred, animationSpec = tween(900), label = "coverBackdrop", modifier = Modifier.fillMaxSize()) { b ->
            if (b != null) Image(
                b, contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = strength; scaleX = 1.2f; scaleY = 1.2f },
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(page.copy(alpha = 0.25f), page.copy(alpha = 0.55f), page.copy(alpha = 0.85f)))))
    }
}

/** a card under the pointer rises a little (eased in and out); nothing moves while the pointer is elsewhere */
fun Modifier.hoverLift(scale: Float = 1.03f): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val s by animateFloatAsState(if (hovered) scale else 1f, tween(180), label = "lift")
    this.hoverable(source).graphicsLayer { scaleX = s; scaleY = s }
}

/** a song's lyrics from LRCLIB: timed lines when it has them, otherwise the plain text, never pretend timing */
sealed interface SongLyrics {
    data class Synced(val lines: List<LyricLine>) : SongLyrics
    data class Plain(val text: List<String>) : SongLyrics
    data object None : SongLyrics
    data class Unreachable(val why: String) : SongLyrics
}

object FullLyrics {
    private val cache = HashMap<String, SongLyrics>()

    suspend fun of(song: Song): SongLyrics = withContext(Dispatchers.IO) {
        synchronized(cache) { cache[song.id] }?.let { return@withContext it }
        // the timed lines first, the way Lyrics has always looked them up (and cached them)
        Lyrics.synced(song)?.let { val r = SongLyrics.Synced(it); synchronized(cache) { cache[song.id] = r }; return@withContext r }
        val artist = java.net.URLEncoder.encode(song.artists.firstOrNull()?.second.orEmpty(), "UTF-8")
        val title = java.net.URLEncoder.encode(song.title.substringBefore(" (").substringBefore(" [").substringBefore(" |"), "UTF-8")
        val url = "https://lrclib.net/api/get?artist_name=$artist&track_name=$title" + if (song.duration > 0) "&duration=${song.duration}" else ""
        val r = try {
            Cloud.http.newCall(Request.Builder().url(url).header("User-Agent", "REPLAY for Windows ${com.etclabs.replay.desktop.BuildConfig.VERSION} (ETC Labs)").build()).execute().use { res ->
                when {
                    res.code == 404 -> SongLyrics.None
                    !res.isSuccessful -> SongLyrics.Unreachable("the lyrics service answered ${res.code}")
                    else -> {
                        val j = JSONObject(res.body!!.string())
                        Lyrics.parse(j.optString("syncedLyrics"))?.let { SongLyrics.Synced(it) }
                            ?: j.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { p -> SongLyrics.Plain(p.lines()) }
                            ?: SongLyrics.None
                    }
                }
            }
        } catch (e: java.io.IOException) {
            SongLyrics.Unreachable("couldn't reach the lyrics service")
        }
        if (r !is SongLyrics.Unreachable) synchronized(cache) { cache[song.id] = r }
        r
    }
}

/** what the catalogue says about a song beyond its listing (asked once per song, only when its page opens) */
data class SongFacts(val album: String?, val released: String?, val views: Long?, val channel: String?)

object SongInfo {
    private val cache = HashMap<String, SongFacts>()

    suspend fun of(song: Song): SongFacts? = withContext(Dispatchers.IO) {
        synchronized(cache) { cache[song.id] }?.let { return@withContext it }
        val yt = Tools.ytDlp ?: return@withContext null
        val out = Tools.run(
            yt, "--skip-download", "--no-warnings", "--no-playlist",
            "--print", "album:%(album)s", "--print", "release:%(release_date,release_year,upload_date)s",
            "--print", "views:%(view_count)s", "--print", "channel:%(channel)s",
            "https://music.youtube.com/watch?v=${song.id}", timeoutSec = 30,
        )?.lines().orEmpty()
        fun field(k: String) = out.firstOrNull { it.startsWith("$k:") }?.removePrefix("$k:")?.trim()?.takeIf { it.isNotBlank() && it != "NA" && it != "None" }
        if (out.isEmpty()) return@withContext null
        val raw = field("release")
        val released = raw?.let { r ->
            when {
                r.length == 8 && r.all(Char::isDigit) -> runCatching { java.time.LocalDate.parse(r, java.time.format.DateTimeFormatter.BASIC_ISO_DATE).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")) }.getOrNull()
                r.length == 4 && r.all(Char::isDigit) -> r
                else -> null
            }
        }
        val facts = SongFacts(field("album"), released, field("views")?.toLongOrNull(), field("channel")?.removeSuffix(" - Topic"))
        synchronized(cache) { cache[song.id] = facts }
        facts
    }
}

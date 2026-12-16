// PresenceActivity.kt

package com.mochyy.mochymusic.discord

import android.net.Uri
import com.mochyy.mochymusic.etc.EtcBrand
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

// one discord status worked out from the song and the user's settings, the discord page draws its preview from this same object so what the user sees there is what their friends see
data class PresenceActivity(
    val kind: PresenceKind,
    val name: String,
    val details: String?,
    /** where tapping the song name goes */
    val detailsUrl: String?,
    val state: String?,
    val largeImage: PresencePicture?,
    val largeText: String?,
    val smallImage: PresencePicture?,
    val smallText: String?,
    val startMs: Long?,
    val endMs: Long?,
    val buttons: List<Link>,
) {
    data class Link(val label: String, val url: String)

    // whether sending this instead of the other would change anythign people can see, the times drift a little with every read of the player so only a jump like a seek counts
    /**
     * REPLAY Listen Together: a "Listen with me" link first (Discord shows at most two buttons, so it takes the first
     * place and keeps one of the person's own); nothing changes when there's no link to offer.
     */
    fun withListenButton(url: String?, label: String): PresenceActivity =
        // the song's own link points at the invitation too while one is on offer: tapping the title used to open
        // YouTube Music, which is what friends ended up on instead of REPLAY
        if (url.isNullOrBlank()) this else copy(
            detailsUrl = url,
            buttons = (listOf(Link(label.take(32), url)) + buttons.filter { it.url != url }).take(2),
        )

    fun looksLike(other: PresenceActivity?): Boolean {
        if (other == null) return false
        fun near(a: Long?, b: Long?) = (a == null && b == null) || (a != null && b != null && abs(a - b) < TimeSlackMs)
        return copy(startMs = null, endMs = null) == other.copy(startMs = null, endMs = null) &&
            near(startMs, other.startMs) && near(endMs, other.endMs)
    }

    /** The activity as Discord's gateway takes it, with the pictures already handed to Discord. */
    fun toJson(applicationId: String, largeAsset: String?, smallAsset: String?): JsonObject = buildJsonObject {
        put("name", name)
        put("type", kind.discordType)
        put("application_id", applicationId)
        details?.let { put("details", it) }
        detailsUrl?.let { put("details_url", it) }
        state?.let { put("state", it) }
        if (startMs != null) {
            putJsonObject("timestamps") {
                put("start", startMs)
                endMs?.let { put("end", it) }
            }
        }
        // Discord only shows the small picture next to a big one
        if (largeAsset != null) {
            putJsonObject("assets") {
                put("large_image", largeAsset)
                largeText?.let { put("large_text", it) }
                if (smallAsset != null) {
                    put("small_image", smallAsset)
                    smallText?.let { put("small_text", it) }
                }
            }
        }
        if (buttons.isNotEmpty()) {
            put("buttons", buildJsonArray { buttons.forEach { add(JsonPrimitive(it.label)) } })
            putJsonObject("metadata") {
                put("button_urls", buildJsonArray { buttons.forEach { add(JsonPrimitive(it.url)) } })
            }
        }
    }

    companion object {
        private const val TimeSlackMs = 2_500L

        fun build(playing: NowPlaying, chosen: PresenceSettings, nowMs: Long): PresenceActivity {
            // REPLAY: what the user keeps private is taken out before anything is built, so it can't reach Discord
            val track = playing.copy(
                title = if (chosen.showSong) playing.title else "",
                album = if (chosen.showSong) playing.album else null,
                artist = if (chosen.showArtist) playing.artist else "",
                artworkUrl = if (chosen.showArtwork) playing.artworkUrl else null,
                artistArtworkUrl = if (chosen.showArtwork) playing.artistArtworkUrl else null,
            )
            val settings = if (chosen.showArtwork) chosen else chosen.copy(
                largeImage = if (chosen.largeImage == PresenceImage.CUSTOM) PresenceImage.CUSTOM else PresenceImage.APP_LOGO,
                smallImage = chosen.smallImage.takeIf { it in PrivateSafeImages } ?: PresenceImage.OFF,
            )
            // a name line built on a hidden part says just the app's name instead
            val hidden = buildList { if (!chosen.showSong) { add("{name}"); add("{album}") }; if (!chosen.showArtist) add("{artist}") }
            val nameTemplate = if (hidden.any { it in settings.name }) "{app}" else settings.name
            val (start, end) = if (chosen.showProgress) timesOf(track, settings.kind, nowMs) else null to null
            return PresenceActivity(
                kind = settings.kind,
                // the name is the one line Discord insists on
                name = PresenceText.line(nameTemplate, track) ?: PresenceText.AppName,
                details = PresenceText.line(settings.details, track),
                // the song title never links to YouTube Music; only a live Listen with me invitation gives it a link
                detailsUrl = null,
                state = PresenceText.line(settings.state, track),
                largeImage = PresenceImages.pick(settings.largeImage, track, nowMs, settings.spin, settings.largeCustomImage, settings.canvasFps, settings.canvasSize) ?: PresencePicture.Logo,
                largeText = PresenceText.line(settings.largeText, track),
                smallImage = PresenceImages.pick(settings.smallImage, track, nowMs, settings.spin, settings.smallCustomImage, settings.canvasFps, settings.canvasSize),
                smallText = PresenceText.line(settings.smallText, track),
                startMs = start,
                endMs = end,
                buttons = if (!chosen.showButtons) emptyList() else listOf(settings.button1, settings.button2).mapNotNull { button ->
                    // a button that would give away a hidden song is left off, and so is one with nowhere real to go
                    if (!chosen.showSong && button.target != PresenceButtonTarget.MOCHY) return@mapNotNull null
                    val url = button.target.linkFor(track) ?: return@mapNotNull null
                    PresenceText.line(button.text, track, maxLength = 32)
                        ?.let { Link(label = it, url = url) }
                },
            )
        }

        // pictures that never show the song: fine to keep when artwork is switched off
        private val PrivateSafeImages = setOf(PresenceImage.OFF, PresenceImage.PLAYBACK_STATUS, PresenceImage.APP_LOGO, PresenceImage.CUSTOM)

        // listening gets a bar from start to end and playing counts up like a game, a paused song gets neither or discord would carry on moving the bar
        private fun timesOf(track: NowPlaying, kind: PresenceKind, nowMs: Long): Pair<Long?, Long?> {
            if (!track.isPlaying || track.durationMs <= 0) return null to null
            val speed = track.speed.coerceAtLeast(0.1f)
            val start = nowMs - (track.positionAt(nowMs) / speed).toLong()
            val end = start + (track.durationMs / speed).toLong()
            return start to end.takeIf { kind == PresenceKind.LISTENING }
        }
    }
}

/** The page a button opens for [track]: the song itself where REPLAY knows it, a search otherwise; null when there's no real page. */
fun PresenceButtonTarget.linkFor(track: NowPlaying): String? {
    val query = Uri.encode("${track.title} ${track.artist}".trim())
    return when (this) {
        PresenceButtonTarget.YOUTUBE_MUSIC ->
            if (track.isYouTube) "https://music.youtube.com/watch?v=${track.mediaId}"
            else "https://music.youtube.com/search?q=$query"
        PresenceButtonTarget.SPOTIFY -> "https://open.spotify.com/search/$query"
        PresenceButtonTarget.APPLE_MUSIC -> "https://music.apple.com/search?term=$query"
        PresenceButtonTarget.TIDAL -> "https://listen.tidal.com/search?q=$query"
        PresenceButtonTarget.MOCHY -> EtcBrand.DownloadPageUrl
    }
}

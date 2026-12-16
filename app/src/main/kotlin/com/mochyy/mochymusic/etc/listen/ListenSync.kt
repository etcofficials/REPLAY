// ListenSync.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.listen

import kotlin.math.abs

/** the song a session is on: enough for each device to find and play it from its own music source */
data class ListenTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val artwork: String?,
    val durationMs: Long,
)

/**
 * A session's playback as the server last recorded it: [positionMs] was the position at the server's time [stateAtMs].
 * [version] goes up with every change, so an older message arriving late is ignored.
 */
data class ListenState(
    val track: ListenTrack?,
    val positionMs: Long,
    val playing: Boolean,
    val stateAtMs: Long,
    val version: Long,
)

/** what this device's player is doing right now */
data class LocalPlayback(val trackId: String?, val positionMs: Long, val playing: Boolean)

/** one step a guest's player takes to match the session */
sealed interface SyncStep {
    data class PlayTrack(val track: ListenTrack, val positionMs: Long, val playing: Boolean) : SyncStep
    data class Seek(val positionMs: Long) : SyncStep
    data object Play : SyncStep
    data object Pause : SyncStep
}

object ListenSync {
    /** further apart than this and the guest seeks; closer is left alone so a guest isn't nudged all the time */
    const val DriftToleranceMs = 2_000L

    /**
     * Where the session's song is at this moment. The server's clock is the reference: [clockOffsetMs] is how far the
     * server's clock runs ahead of this phone's (from a reply carrying the server's "now"), so both sides agree
     * whatever the phones' own clocks say. A paused session stays where it was; a playing one has moved on.
     */
    fun expectedPosition(state: ListenState, localNowMs: Long, clockOffsetMs: Long): Long {
        val base = state.positionMs.coerceAtLeast(0)
        if (!state.playing) return base
        val serverNow = localNowMs + clockOffsetMs
        val moved = (serverNow - state.stateAtMs).coerceAtLeast(0)
        val position = base + moved
        val length = state.track?.durationMs ?: 0
        return if (length > 0) position.coerceAtMost(length) else position
    }

    /**
     * What a guest's player has to do to match [state]: nothing when it already matches (within
     * [DriftToleranceMs]); the session's song at the right place when the song differs; otherwise a seek and/or
     * play/pause. A session with no song stops nothing and starts nothing.
     */
    fun plan(state: ListenState, local: LocalPlayback, localNowMs: Long, clockOffsetMs: Long): List<SyncStep> {
        val track = state.track ?: return emptyList()
        val target = expectedPosition(state, localNowMs, clockOffsetMs)
        if (local.trackId != track.id) return listOf(SyncStep.PlayTrack(track, target, state.playing))
        val steps = ArrayList<SyncStep>(2)
        if (abs(local.positionMs - target) > DriftToleranceMs) steps += SyncStep.Seek(target)
        if (state.playing && !local.playing) steps += SyncStep.Play
        if (!state.playing && local.playing) steps += SyncStep.Pause
        return steps
    }

    /** newer than what's applied already (late or repeated messages are dropped) */
    fun isNewer(incoming: ListenState, applied: ListenState?): Boolean = applied == null || incoming.version > applied.version

    /** invitation codes as people type or paste them: letters and digits only, upper case, exactly ten */
    fun normalizeCode(raw: String): String? =
        raw.filter { it.isLetterOrDigit() }.uppercase().takeIf { it.length == 10 && it.all { c -> c in CodeAlphabet } }

    /** a code shown to people, in two halves: ABCDE-FGHJK */
    fun displayCode(code: String): String = if (code.length == 10) code.substring(0, 5) + "-" + code.substring(5) else code

    /** the HTTPS invitation page for [code]: it opens REPLAY when it's installed and explains how to get it when not */
    fun inviteUrl(code: String): String = "$InvitePage?c=$code"

    /** the code in an invitation link: replay://listen/<code> or the HTTPS invitation page with ?c=<code> */
    fun codeFromLink(scheme: String?, host: String?, path: List<String>, query: (String) -> String?): String? = when {
        scheme == "replay" && host == "listen" -> path.firstOrNull()?.let(::normalizeCode)
        // the site's current address (/ETC-LABS/) and the one before it was renamed (/etc-lab/), so links already shared still work
        scheme == "https" && host == InviteHost && path.size >= 2 && path[1] == "listen" && path[0] in SitePaths -> query("c")?.let(::normalizeCode)
        else -> null
    }

    const val InviteHost = "etcofficials.github.io"
    const val InvitePage = "https://$InviteHost/ETC-LABS/listen/"
    private val SitePaths = setOf("ETC-LABS", "etc-lab")
    private const val CodeAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
}

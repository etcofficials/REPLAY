// TrackGap.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.playback

/**
 * REPLAY's transition rule: one song is heard at a time, and between two different songs there are at least [GapMs]
 * of silence, however the change happens (a song ending, Next or Previous in the app, the notification or the lock
 * screen, a song picked from the queue or a list, Listen Together).
 *
 * The rule is enforced by the playback engine (MusicService), not the screens:
 * - no second player is ever started (blended skips, crossfades and Crossmix hand-overs are off), so two songs can't
 *   sound together;
 * - a song that ends pauses at its end (pauseAtEndOfMediaItems), the next is loaded silently, and it starts once the
 *   gap has passed;
 * - a song changed while another was being heard is held silent until the gap has passed since that one stopped.
 *   Several changes in a row keep counting from the last song actually heard, so rapid skips give one gap.
 */
object TrackGap {
    const val GapMs = 2_000L

    /**
     * How long [song] must stay silent before it may be heard, given the last song heard ([lastHeardSong]) and when
     * it stopped ([lastHeardEndMs]). 0 when it may play now: no song before it, the same song (a seek or a restart),
     * or the gap has already passed.
     */
    fun holdMs(nowMs: Long, song: String?, lastHeardSong: String?, lastHeardEndMs: Long, gapMs: Long = GapMs): Long {
        if (song == null || lastHeardSong == null || song == lastHeardSong) return 0L
        return (lastHeardEndMs + gapMs - nowMs).coerceAtLeast(0L)
    }
}

/**
 * The bookkeeping for "start the next song once the gap has passed", kept free of Android so it can be tested.
 *
 * Times come from the caller's monotonic clock; REPLAY passes SystemClock.elapsedRealtime(), which keeps counting
 * while the phone sleeps (the coroutine delay doesn't), so a gap that ended while the screen was off is seen as
 * over the moment anything runs again.
 */
class GapGate(private val gapMs: Long = TrackGap.GapMs) {
    private var dueAtMs = 0L
    private var pending = false
    private var lastEndAtMs = 0L
    private var anyEnd = false

    /** a song reached its end: false when it's a repeat of the one already being handled (a duplicate callback) */
    fun songEnded(nowMs: Long): Boolean {
        if (pending || (anyEnd && nowMs - lastEndAtMs < DuplicateWindowMs)) return false
        anyEnd = true
        lastEndAtMs = nowMs
        return true
    }

    /** the next song starts [delayMs] from now (the full gap unless a different hold is given) */
    fun schedule(nowMs: Long, delayMs: Long = gapMs) {
        pending = true
        dueAtMs = nowMs + delayMs
    }

    fun cancel() {
        pending = false
    }

    val isPending: Boolean get() = pending

    /** the gap has passed and the song hasn't been started yet */
    fun isDue(nowMs: Long): Boolean = pending && nowMs >= dueAtMs

    /** the song was started: nothing is waiting any more */
    fun started() {
        pending = false
    }

    private companion object {
        /** a second end-of-song report this soon after the first is the same song ending, not another */
        const val DuplicateWindowMs = 1_500L
    }
}

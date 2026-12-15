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
    private var nextGeneration = 0L
    private var activeGeneration: Long? = null

    /** a song reached its end: false when it's a repeat of the one already being handled (a duplicate callback) */
    @Synchronized
    fun songEnded(nowMs: Long): Boolean {
        if (pending || (anyEnd && nowMs - lastEndAtMs < DuplicateWindowMs)) return false
        anyEnd = true
        lastEndAtMs = nowMs
        return true
    }

    /** the next song starts [delayMs] from now (the full gap unless a different hold is given) */
    @Synchronized
    fun schedule(nowMs: Long, delayMs: Long = gapMs): Long {
        val generation = ++nextGeneration
        activeGeneration = generation
        pending = true
        dueAtMs = nowMs + delayMs
        return generation
    }

    @Synchronized
    fun cancel() {
        pending = false
        activeGeneration = null
    }

    val isPending: Boolean
        @Synchronized get() = pending

    val currentGeneration: Long?
        @Synchronized get() = activeGeneration

    /** the gap has passed and the current generation hasn't been started yet */
    @Synchronized
    fun isDue(nowMs: Long, generation: Long): Boolean =
        pending && activeGeneration == generation && nowMs >= dueAtMs

    /** Starts exactly the current due generation while preventing a replacement from racing the callback. */
    @Synchronized
    fun startIfDue(nowMs: Long, generation: Long, start: () -> Unit): Boolean {
        if (!isDue(nowMs, generation)) return false
        pending = false
        start()
        return true
    }

    /** Tracks which schedule owns release rights to the shared wake lock. */
    @Synchronized
    fun isCurrent(generation: Long): Boolean = activeGeneration == generation

    private companion object {
        /** a second end-of-song report this soon after the first is the same song ending, not another */
        const val DuplicateWindowMs = 1_500L
    }
}

/**
 * Prevents cleanup from a cancelled schedule from releasing a wake lock now owned by a newer schedule.
 */
class GapWakeLockOwnership {
    private var ownerGeneration: Long? = null

    @Synchronized
    fun claim(generation: Long) {
        ownerGeneration = generation
    }

    @Synchronized
    fun release(generation: Long, release: () -> Unit): Boolean {
        if (ownerGeneration != generation) return false
        release()
        ownerGeneration = null
        return true
    }
}

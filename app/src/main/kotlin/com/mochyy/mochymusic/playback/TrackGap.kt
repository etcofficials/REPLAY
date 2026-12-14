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

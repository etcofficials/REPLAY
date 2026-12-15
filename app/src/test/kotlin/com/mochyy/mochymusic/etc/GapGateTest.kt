package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.playback.GapGate
import com.mochyy.mochymusic.playback.GapWakeLockOwnership
import com.mochyy.mochymusic.playback.TrackGap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// ETC Labs: the next song starts by itself after the 2 s gap, however the phone spent it (1.4.1)
class GapGateTest {
    @Test
    fun theNextSongIsDueAfterTheGapAndNotBefore() {
        val g = GapGate()
        assertTrue(g.songEnded(10_000))
        val generation = g.schedule(10_000)
        assertFalse(g.isDue(11_999, generation))
        assertTrue(g.isDue(12_000, generation))
    }

    @Test
    fun aGapThatEndedWhileThePhoneSleptIsDueTheMomentAnythingRuns() {
        // elapsedRealtime kept counting through a 90 s sleep that held the coroutine timer up
        val g = GapGate()
        val generation = g.schedule(10_000)
        assertTrue(g.isDue(100_000, generation))
    }

    @Test
    fun theSongIsStartedOnce() {
        val g = GapGate()
        val generation = g.schedule(0)
        assertTrue(g.isDue(2_500, generation))
        assertTrue(g.startIfDue(2_500, generation) {})
        assertFalse("nothing is waiting any more", g.isDue(3_000, generation))
        assertFalse(g.isPending)
    }

    @Test
    fun aPauseCancelsTheWait() {
        val g = GapGate()
        val generation = g.schedule(0)
        g.cancel()
        assertFalse(g.isDue(60_000, generation))
    }

    @Test
    fun aDuplicateEndOfSongReportDoesNotMoveTheQueueTwice() {
        val g = GapGate()
        assertTrue(g.songEnded(5_000))
        val generation = g.schedule(5_000, 100)
        assertFalse("while the gap is pending", g.songEnded(5_100))
        assertTrue(g.startIfDue(5_100, generation) {})
        assertFalse("right after it, the same ending again", g.songEnded(5_200))
        assertTrue("a genuine next ending much later", g.songEnded(200_000))
    }

    @Test
    fun onlyTheNewestOverlappingScheduleCanBecomeDue() {
        val g = GapGate()
        val first = g.schedule(0)
        val second = g.schedule(500)
        var starts = 0

        assertFalse(g.isDue(2_000, first))
        assertFalse(g.startIfDue(2_000, first) { starts++ })
        assertTrue(g.isDue(2_500, second))
        assertTrue(g.startIfDue(2_500, second) { starts++ })
        assertEquals(1, starts)
    }

    @Test
    fun cancellationInvalidatesTheScheduledGeneration() {
        val g = GapGate()
        val cancelled = g.schedule(0)
        g.cancel()
        var starts = 0

        assertFalse(g.isCurrent(cancelled))
        assertFalse(g.isDue(10_000, cancelled))
        assertFalse(g.startIfDue(10_000, cancelled) { starts++ })
        assertEquals(0, starts)
    }

    @Test
    fun staleGenerationCannotStartAfterANewerSchedule() {
        val g = GapGate()
        val stale = g.schedule(0)
        val active = g.schedule(1_000)
        var starts = 0

        assertFalse(g.startIfDue(3_000, stale) { starts++ })
        assertTrue(g.isDue(3_000, active))
        assertTrue(g.startIfDue(3_000, active) { starts++ })
        assertEquals(1, starts)
    }

    @Test
    fun staleCleanupCannotReleaseTheNewerWakeLockOwner() {
        val owner = GapWakeLockOwnership()
        var released = 0
        owner.claim(1)
        owner.claim(2)

        assertFalse(owner.release(1) { released++ })
        assertEquals(0, released)
        assertTrue(owner.release(2) { released++ })
        assertEquals(1, released)
        assertFalse(owner.release(2) { released++ })
    }

    @Test
    fun theGapIsStillTwoSecondsAndTheEngineKeepsTheCpuAwakeThroughIt() {
        assertEquals(2_000L, TrackGap.GapMs)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/kotlin").isDirectory }
        val src = File(root, "app/src/main/kotlin/com/mochyy/mochymusic/playback/MusicService.kt").readText()
        assertTrue("a wake lock through the gap", src.contains("\"replay:trackgap\""))
        assertTrue("a late timer is caught up by player events", src.contains("!player.playWhenReady && generation != null) startNextAfterGap(generation)"))
        assertTrue("no second player", src.contains("const val StrictTrackGaps = true"))
    }
}

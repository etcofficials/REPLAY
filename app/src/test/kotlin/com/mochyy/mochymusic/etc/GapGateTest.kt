package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.playback.GapGate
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
        g.schedule(10_000)
        assertFalse(g.isDue(11_999))
        assertTrue(g.isDue(12_000))
    }

    @Test
    fun aGapThatEndedWhileThePhoneSleptIsDueTheMomentAnythingRuns() {
        // elapsedRealtime kept counting through a 90 s sleep that held the coroutine timer up
        val g = GapGate()
        g.schedule(10_000)
        assertTrue(g.isDue(100_000))
    }

    @Test
    fun theSongIsStartedOnce() {
        val g = GapGate()
        g.schedule(0)
        assertTrue(g.isDue(2_500))
        g.started()
        assertFalse("nothing is waiting any more", g.isDue(3_000))
        assertFalse(g.isPending)
    }

    @Test
    fun aPauseCancelsTheWait() {
        val g = GapGate()
        g.schedule(0)
        g.cancel()
        assertFalse(g.isDue(60_000))
    }

    @Test
    fun aDuplicateEndOfSongReportDoesNotMoveTheQueueTwice() {
        val g = GapGate()
        assertTrue(g.songEnded(5_000))
        g.schedule(5_000)
        assertFalse("while the gap is pending", g.songEnded(5_100))
        g.started()
        assertFalse("right after it, the same ending again", g.songEnded(6_000))
        assertTrue("a genuine next ending much later", g.songEnded(200_000))
    }

    @Test
    fun theGapIsStillTwoSecondsAndTheEngineKeepsTheCpuAwakeThroughIt() {
        assertEquals(2_000L, TrackGap.GapMs)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/kotlin").isDirectory }
        val src = File(root, "app/src/main/kotlin/com/mochyy/mochymusic/playback/MusicService.kt").readText()
        assertTrue("a wake lock through the gap", src.contains("\"replay:trackgap\""))
        assertTrue("a late timer is caught up by player events", src.contains("if (gapGate.isPending && !player.playWhenReady) startNextAfterGap()"))
        assertTrue("no second player", src.contains("const val StrictTrackGaps = true"))
    }
}

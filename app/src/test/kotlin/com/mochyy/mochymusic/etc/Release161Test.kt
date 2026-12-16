package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.home.Fetched
import com.mochyy.mochymusic.etc.home.LoadProblem
import com.mochyy.mochymusic.etc.home.firstReleases
import com.mochyy.mochymusic.etc.home.problemOf
import com.mochyy.mochymusic.playback.GapSelfChanges
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// ETC Labs 1.6.1: a skip starts the next song (the gap's own pause is never taken for the listener's), and New Releases
// tells a failing source from a genuinely empty one
class Release161Test {
    @Test
    fun theGapsOwnPauseIsRecognisedEvenWhenItsEventArrivesLate() {
        val self = GapSelfChanges()
        // a skip: the engine pauses the new song for the gap from inside a player callback; the event comes later
        self.expectPause(wasPlaying = true)
        assertTrue("the late pause event is ours, so the gap's timer is kept", self.consume(playWhenReady = false))
        assertFalse("the next pause is the listener's own", self.consume(playWhenReady = false))
    }

    @Test
    fun aPauseThatChangesNothingIsNotCounted() {
        val self = GapSelfChanges()
        self.expectPause(wasPlaying = false) // already paused: the player sends no event
        assertFalse("a later real pause by the listener still cancels the gap", self.consume(playWhenReady = false))
    }

    @Test
    fun resumesAndPausesAreCountedSeparately() {
        val self = GapSelfChanges()
        self.expectResume(wasPlaying = false)
        self.expectPause(wasPlaying = true)
        assertTrue(self.consume(playWhenReady = false))
        assertTrue(self.consume(playWhenReady = true))
        assertFalse(self.consume(playWhenReady = true))
        self.expectResume(wasPlaying = false)
        self.reset()
        assertFalse("a reset forgets what was on its way", self.consume(playWhenReady = true))
    }

    @Test
    fun anUnreadableAnswerIsASourceErrorNotEmpty() {
        assertEquals(LoadProblem.SourceError, problemOf(listOf(IllegalStateException("The pack's new releases answer couldn't be read"))))
        assertEquals(LoadProblem.Offline, problemOf(listOf(java.io.IOException("no connection"))))
        assertEquals(LoadProblem.Empty, problemOf(emptyList()))
    }

    @Test
    fun theFirstSourceWithReleasesWinsAndFailuresAreReportedAsSuch() = runBlocking {
        val failing: suspend () -> Result<List<com.mochyy.mochymusic.module.catalog.AlbumItem>> = { Result.failure(IllegalStateException("unreadable")) }
        val empty: suspend () -> Result<List<com.mochyy.mochymusic.module.catalog.AlbumItem>> = { Result.success(emptyList()) }
        val got = firstReleases(listOf(failing, empty))
        assertTrue(got is Fetched.Problem && got.why == LoadProblem.SourceError)
        val none = firstReleases(listOf(empty, empty))
        assertTrue("only sources that all answer empty make an empty section", none is Fetched.Problem && none.why == LoadProblem.Empty)
    }
}

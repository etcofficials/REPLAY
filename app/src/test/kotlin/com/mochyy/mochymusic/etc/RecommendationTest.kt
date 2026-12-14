package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.backend.NoBackendInstalledException
import com.mochyy.mochymusic.backend.NoPackAnswerException
import com.mochyy.mochymusic.etc.home.LoadProblem
import com.mochyy.mochymusic.etc.home.problemOf
import com.mochyy.mochymusic.etc.intel.blendSuggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// ETC Labs: Suggested for You for new and existing listeners, and saying the real reason when it can't
class RecommendationTest {
    private data class Song(val id: String, val artist: String)

    private fun blend(personal: List<Song>, discovery: List<Song>, size: Int = 24) =
        blendSuggestions(personal, discovery, idOf = { it.id }, artistOf = { it.artist }, size = size)

    @Test
    fun aNewListenerGetsAFullRowFromDiscoveryAlone() {
        val discovery = (1..30).map { Song("d$it", "artist$it") }
        val row = blend(emptyList(), discovery)
        assertEquals(24, row.size)
        assertTrue(row.all { it.id.startsWith("d") })
    }

    @Test
    fun personalAndDiscoveryAreMixedThreeToTwo() {
        val personal = (1..20).map { Song("p$it", "pa$it") }
        val discovery = (1..20).map { Song("d$it", "da$it") }
        val row = blend(personal, discovery, size = 10)
        assertEquals(listOf("p1", "p2", "p3", "d1", "d2", "p4", "p5", "p6", "d3", "d4"), row.map { it.id })
    }

    @Test
    fun discoveryFillsInWhenPersonalRunsOut() {
        val row = blend(listOf(Song("p1", "a")), (1..5).map { Song("d$it", "b$it") })
        assertEquals(listOf("p1", "d1", "d2", "d3", "d4", "d5"), row.map { it.id })
    }

    @Test
    fun noArtistTakesOverTheRow() {
        val personal = (1..10).map { Song("p$it", "Same Artist") }
        val discovery = (1..10).map { Song("d$it", "same artist ") }
        val row = blend(personal, discovery)
        assertEquals(2, row.size)
    }

    @Test
    fun aSongIsSuggestedOnce() {
        val row = blend(listOf(Song("x", "a"), Song("y", "b")), listOf(Song("x", "a"), Song("z", "c")))
        assertEquals(listOf("x", "y", "z"), row.map { it.id })
    }

    @Test
    fun theRealReasonIsGiven() {
        assertEquals(LoadProblem.Offline, problemOf(listOf(java.net.UnknownHostException("music.youtube.com"))))
        assertEquals(LoadProblem.SourceError, problemOf(listOf(IllegalStateException("parse"))))
        assertEquals(LoadProblem.Empty, problemOf(emptyList()))
        // no music source installed, or the source answered nothing: not the connection's fault
        assertEquals(LoadProblem.SourceError, problemOf(listOf(NoBackendInstalledException())))
        assertEquals(LoadProblem.SourceError, problemOf(listOf(NoPackAnswerException())))
    }
}

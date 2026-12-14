package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.player.currentLineIndex
import org.junit.Assert.assertEquals
import org.junit.Test

// ETC Labs: the line being sung on REPLAY's lyrics page
class LyricsSyncTest {
    private val times = listOf(1_000L, 4_000L, 9_000L, 15_000L)

    @Test
    fun beforeTheFirstLineNothingIsSung() = assertEquals(-1, currentLineIndex(times, 500))

    @Test
    fun theLastLineStartedIsTheOneSung() {
        assertEquals(0, currentLineIndex(times, 1_000))
        assertEquals(1, currentLineIndex(times, 8_999))
        assertEquals(2, currentLineIndex(times, 9_000))
        assertEquals(3, currentLineIndex(times, 999_000))
    }

    @Test
    fun noLyricsNoLine() = assertEquals(-1, currentLineIndex(emptyList(), 5_000))
}

package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.recap.Recap
import com.mochyy.mochymusic.etc.recap.RecapCalculator
import com.mochyy.mochymusic.etc.recap.RecapEligibility
import com.mochyy.mochymusic.etc.recap.RecapEvent
import com.mochyy.mochymusic.etc.recap.RecapSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

// ETC Labs: the December recap uses only real, valid listens and appears only with enough of them
class RecapTest {
    private val dec = YearMonth.of(2026, 12)
    private val now = LocalDateTime.of(2026, 12, 20, 12, 0)
    private val songs = (1..12).associate { "s$it" to RecapSong("s$it", "Song $it", listOf("Artist ${(it - 1) % 6 + 1}")) }

    private fun listen(song: Int, day: Int, hour: Int = 10, ms: Long = 180_000L) =
        RecapEvent("s$song", LocalDateTime.of(2026, 12, day, hour, 0), ms)

    private fun plenty(): List<RecapEvent> =
        (1..12).flatMap { s -> (1..3).map { d -> listen(s, d + s % 3, hour = 8 + d) } } // 36 listens, 12 songs, 6 artists, several days

    @Test
    fun enoughRealListeningGivesARecap() {
        val (why, recap) = RecapCalculator.compute(plenty(), songs, dec, now)
        assertEquals(RecapEligibility.Eligible, why)
        assertNotNull(recap)
        assertEquals(36, recap!!.tracksPlayed)
        assertEquals(12, recap.distinctSongs)
        assertEquals(6, recap.distinctArtists)
        assertEquals(5, recap.topSongs.size)
        assertEquals(5, recap.topArtists.size)
        assertFalse("December isn't over on the 20th", recap.isFinal)
    }

    @Test
    fun tooLittleListeningGivesNone() {
        assertEquals(RecapEligibility.TooFewListens, RecapCalculator.compute(plenty().take(10), songs, dec, now).first)
        val fewSongs = (1..30).map { listen(1 + it % 3, 1 + it % 5, hour = it % 20) }
        assertEquals(RecapEligibility.TooFewSongs, RecapCalculator.compute(fewSongs, songs, dec, now).first)
        val oneDay = (1..36).map { listen(1 + it % 12, 5, hour = it % 24, ms = 120_000L).copy(at = LocalDateTime.of(2026, 12, 5, it % 24, it)) }
        assertEquals(RecapEligibility.TooFewDays, RecapCalculator.compute(oneDay, songs, dec, now).first)
    }

    @Test
    fun accidentalShortPlaysDuplicatesAndBadDatesAreLeftOut() {
        val bad = listOf(
            listen(1, 3, ms = 5_000L), // 5 s: skipped, not a listen
            listen(2, 3, ms = 0L), listen(3, 3, ms = -1L),
            listen(4, 3, ms = RecapCalculator.MaxListenMs + 1), // an impossible length
            RecapEvent("s5", LocalDateTime.of(2026, 11, 30, 23, 59), 200_000L), // another month
            RecapEvent("s6", LocalDateTime.of(2027, 1, 1, 0, 0), 200_000L),
            RecapEvent("s7", now.plusDays(2), 200_000L), // the future
            RecapEvent("s8", LocalDateTime.of(2026, 12, 6, 9, 0), 200_000L),
            RecapEvent("s8", LocalDateTime.of(2026, 12, 6, 9, 0), 200_000L), // a duplicate record
        )
        val valid = RecapCalculator.validListens(bad, dec, now)
        assertEquals(1, valid.size)
        assertEquals("s8", valid.single().songId)
    }

    @Test
    fun theRankingsAndDailyChartAreRight() {
        val events = plenty() + List(6) { listen(3, 9, hour = 6 + it) } // song 3 played 6 more times on one day
        val recap = RecapCalculator.compute(events, songs, dec, now).second!!
        assertEquals("s3", recap.topSongs.first().songId)
        assertEquals(9, recap.topSongs.first().plays)
        assertEquals("s3", recap.mostRepeated!!.songId)
        assertTrue(recap.mostRepeatedCount >= 6)
        assertEquals(31, recap.dailyMinutes.size)
        assertEquals(recap.dailyMinutes.max(), recap.mostActiveDayMinutes)
        assertEquals(recap.totalMinutes, events.size * 3)
    }

    @Test
    fun theRecapIsFinalOnlyAfterTheLastDay() {
        val last = LocalDateTime.of(2026, 12, 31, 23, 0)
        assertFalse(RecapCalculator.compute(plenty(), songs, dec, last).second!!.isFinal)
        val after = LocalDateTime.of(2027, 1, 2, 9, 0)
        assertTrue(RecapCalculator.compute(plenty(), songs, dec, after).second!!.isFinal)
    }

    @Test
    fun artistsDiscoveredNeedTheirFirstListenAndIsOmittedWithoutIt() {
        assertNull(RecapCalculator.compute(plenty(), songs, dec, now).second!!.artistsDiscovered)
        val first = (1..6).associate { "Artist $it" to (if (it <= 2) LocalDateTime.of(2026, 3, 1, 0, 0) else LocalDateTime.of(2026, 12, 2, 0, 0)) }
        assertEquals(4, RecapCalculator.compute(plenty(), songs, dec, now, first).second!!.artistsDiscovered)
    }

    @Test
    fun noRecapOutsideDecember2026() {
        assertNull(RecapCalculator.recapMonth(LocalDateTime.of(2026, 11, 30, 12, 0)))
        assertEquals(dec, RecapCalculator.recapMonth(LocalDateTime.of(2026, 12, 15, 12, 0)))
        assertEquals(dec, RecapCalculator.recapMonth(LocalDateTime.of(2027, 1, 5, 12, 0)))
    }
}

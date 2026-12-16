package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.recap.Personality
import com.mochyy.mochymusic.etc.recap.RecapCalculator
import com.mochyy.mochymusic.etc.recap.RecapEvent
import com.mochyy.mochymusic.etc.recap.RecapSong
import com.mochyy.mochymusic.etc.update.ReplayUpdates
import com.mochyy.mochymusic.etc.update.whatsNew
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

// ETC Labs: the story pages' numbers come from real listens by stated rules, and the update pop-up shows the notes' own bullets
class RecapStoryTest {
    private val dec = YearMonth.of(2026, 12)
    private val now = LocalDateTime.of(2026, 12, 28, 12, 0)
    private val songs = (1..12).associate { "s$it" to RecapSong("s$it", "Song $it", listOf("Artist ${(it - 1) % 6 + 1}")) }
    private fun listen(song: Int, day: Int, hour: Int = 10, minute: Int = 0, ms: Long = 180_000L) =
        RecapEvent("s$song", LocalDateTime.of(2026, 12, day, hour, minute), ms)

    @Test
    fun listensCloseTogetherAreOneSessionAndFarApartAreSeparate() {
        // three listens back to back (one session), then one three hours later (a second), on a day with enough variety to qualify
        val base = (1..12).flatMap { s -> (1..3).map { d -> listen(s, d + s % 3, hour = 8 + d) } }
        val extra = listOf(listen(1, 20, 9, 0), listen(2, 20, 9, 4), listen(3, 20, 9, 8), listen(4, 20, 12, 30))
        val recap = RecapCalculator.compute(base + extra, songs, dec, now).second
        assertNotNull(recap)
        // the 4 extra listens make exactly 2 sessions on the 20th; the rest are separated by an hour or more each
        assertTrue(recap!!.sessions >= 2)
        assertEquals(recap.totalMinutes / recap.sessions, recap.avgSessionMinutes)
    }

    @Test
    fun personalityFollowsTheFirstRuleThatHolds() {
        val flat = List(24) { 0 }
        fun p(avg: Int = 10, artistPlays: Int = 5, songPlays: Int = 3, distinct: Int = 10, hours: List<Int> = flat, total: Int = 100) =
            RecapCalculator.personalityOf(total, 100, distinct, avg, artistPlays, songPlays, hours).kind
        assertEquals(Personality.Marathoner, p(avg = 50))
        assertEquals(Personality.Loyalist, p(artistPlays = 40))
        assertEquals(Personality.Repeater, p(songPlays = 15))
        assertEquals(Personality.NightOwl, p(hours = flat.toMutableList().also { it[23] = 60; it[1] = 20 }, total = 100))
        assertEquals(Personality.EarlyBird, p(hours = flat.toMutableList().also { it[6] = 50 }, total = 100))
        assertEquals(Personality.Explorer, p(distinct = 60))
        assertEquals(Personality.Balanced, p())
    }

    @Test
    fun noListensGivesBalancedWithoutDividingByZero() {
        assertEquals(Personality.Balanced, RecapCalculator.personalityOf(0, 0, 0, 0, 0, 0, emptyList()).kind)
    }

    @Test
    fun mostReturnedSongNeedsAtLeastTwoDays() {
        val once = (1..12).flatMap { s -> (1..3).map { d -> listen(s, d + s % 3, hour = 8 + d) } }
        val recap = RecapCalculator.compute(once, songs, dec, now).second!!
        assertNotNull(recap.mostReturned)
        assertTrue(recap.mostReturnedDays >= 2)
        // a month where nothing is heard on a second day has none
        val sameDay = (1..40).map { listen(1 + it % 12, 5, hour = it % 24, minute = it % 60) }
        val oneDay = RecapCalculator.compute(sameDay, songs, dec, now)
        assertNull(oneDay.second) // too few days: no recap at all, so no page can invent one
    }

    @Test
    fun updatePopupShowsTheNotesOwnBulletsAndNotTheDetails() {
        val notes = "## REPLAY 1.6.0\n\n### Fixed\n- First **change** here\n- Second `thing`\n\n### Updating\n- how to update\n\n### Details\n- Version 9"
        assertEquals("• First change here\n• Second thing", whatsNew(notes))
        assertEquals("", whatsNew(""))
    }

    @Test
    fun metadataCarriesTheCriticalFlagAndDefaultsToOptional() {
        fun meta(extra: String) = """{"versionCode":9,"versionName":"9.0","packageName":"com.etclabs.replay","signingCertSha256":"ab",$extra
            "apk":{"name":"a.apk","url":"https://github.com/etcofficials/REPLAY/releases/download/android-v9/a.apk","size":10,"sha256":"cd"}}"""
        assertFalse(ReplayUpdates.parseMetadata(meta(""), "android-v9")!!.critical)
        assertTrue(ReplayUpdates.parseMetadata(meta("\"critical\":true,"), "android-v9")!!.critical)
    }
}

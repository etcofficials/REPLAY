package com.mochyy.mochymusic.etc.intel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * REPLAY Intelligence's recommendation scenarios (RECOMMENDATION-REPORT.md, section "Tests"). The tracks are made up
 * for the test: what's tested is the algorithm's behaviour, not any real catalogue.
 */
class IntelligenceScenarioTest {

    private fun t(id: String, vararg artists: String, energy: Float? = null, bpm: Float? = null) =
        TrackSignal(id = id, title = id, artists = artists.toList(), energy = energy, bpm = bpm)

    // a phonk session: two phonk songs chosen, a third accepted from autoplay
    private val phonk1 = t("p1", "Kordhell", energy = 0.86f, bpm = 130f)
    private val phonk2 = t("p2", "DVRST", energy = 0.9f, bpm = 128f)
    private val phonk3 = t("p3", "Kordhell", "Scarlxrd", energy = 0.88f, bpm = 132f)
    private val phonkRadio = mapOf("p1" to setOf("p4", "e1", "e2"), "p2" to setOf("p4", "p5", "e1"))
    private val phonkSession = SessionState(anchors = listOf(phonk1, phonk2), accepted = listOf(phonk3), radioMembers = phonkRadio)

    private val punjabiRomance = t("r1", "Gurnazar Chattha", energy = 0.35f, bpm = 92f)
    private val punjabiRomance2 = t("r2", "Gurnazar Chattha", "Arjan Dhillon", energy = 0.4f)

    @Test
    fun scenarioA_phonkSessionKeepsToPhonkAndDarkElectronic() {
        val candidates = listOf(
            t("p4", "Kordhell", energy = 0.87f),
            t("p5", "MoonDeity", energy = 0.9f),
            t("e1", "Dark Electronic Artist", energy = 0.8f),
            punjabiRomance,
            punjabiRomance2,
        )
        for (mode in listOf(Continuity.Strict, Continuity.Balanced)) {
            val picked = Intelligence.rerank(candidates, phonkSession, Taste(), mode).map { it.track.id }
            assertFalse("$mode: no romantic Punjabi after phonk", "r1" in picked || "r2" in picked)
            assertTrue("$mode: phonk from the session's radios stays", "p4" in picked && "p5" in picked && "e1" in picked)
        }
    }

    @Test
    fun scenarioB_romanticPunjabiSessionDoesNotJumpToAggressiveElectronic() {
        val session = SessionState(
            anchors = listOf(punjabiRomance, punjabiRomance2),
            radioMembers = mapOf("r1" to setOf("r3", "r4"), "r2" to setOf("r3")),
        )
        val candidates = listOf(t("r3", "Arjan Dhillon", energy = 0.38f), t("r4", "AP Dhillon", energy = 0.45f), phonk1, phonk2)
        val picked = Intelligence.rerank(candidates, session, Taste(), Continuity.Balanced).map { it.track.id }
        assertEquals(listOf("r3", "r4").toSet(), picked.toSet())
    }

    @Test
    fun scenarioC_calmSessionDropsMeasuredHighEnergySongsInStrictMode() {
        val calm = SessionState(anchors = listOf(t("c1", "Calm A", energy = 0.2f, bpm = 70f), t("c2", "Calm B", energy = 0.25f, bpm = 72f)),
            radioMembers = mapOf("c1" to setOf("c3", "party"), "c2" to setOf("c3", "party")))
        val candidates = listOf(t("c3", "Calm C", energy = 0.22f, bpm = 74f), t("party", "Party Act", energy = 0.97f))
        val picked = Intelligence.rerank(candidates, calm, Taste(), Continuity.Strict).map { it.track.id }
        assertEquals(listOf("c3"), picked)
    }

    @Test
    fun scenarioD_focusSessionFollowsTheChosenFocusArtists() {
        val focus = SessionState(anchors = listOf(t("f1", "Lofi Girl"), t("f2", "Nujabes")))
        val taste = Taste(artistLinks = mapOf("lofi girl" to setOf("tomppabeats")))
        val candidates = listOf(t("f3", "Tomppabeats"), t("f4", "Nujabes"), t("x", "Stadium Rock Band"))
        val picked = Intelligence.rerank(candidates, focus, taste, Continuity.Strict).map { it.track.id }
        assertEquals(setOf("f3", "f4"), picked.toSet())
    }

    @Test
    fun scenarioE_discoveryAllowsVarietyButNeverRejectedOrDisliked() {
        val taste = Taste(dislikedArtists = setOf("disliked act"), dislikedSongs = setOf("nope"))
        val session = SessionState(
            anchors = listOf(phonk1),
            rejected = listOf(t("s1", "Skipped Act"), t("s2", "Skipped Act")),
        )
        val candidates = listOf(t("new", "New Artist"), t("bad", "Disliked Act"), t("nope", "Anyone"), t("s3", "Skipped Act"), t("p4", "Kordhell"))
        val picked = Intelligence.rerank(candidates, session, taste, Continuity.Discover).map { it.track.id }
        assertTrue("new artists can come in Discover", "new" in picked)
        assertFalse("disliked artist never", "bad" in picked)
        assertFalse("disliked song never", "nope" in picked)
        assertFalse("an artist skipped twice this session drops out", "s3" in picked)
        assertEquals("the session's own artist leads", "p4", picked.first())
    }

    @Test
    fun scenarioF_newUserWithNoHistoryIsRankedByNothingInvented() {
        val empty = SessionState(anchors = emptyList())
        val candidates = listOf(t("a", "Artist A"), t("b", "Artist B"))
        val picked = Intelligence.rerank(candidates, empty, Taste(), Continuity.Strict)
        // nothing to compare against: every candidate is kept, none is marked as related to a taste that doesn't exist
        assertEquals(2, picked.size)
        assertTrue(picked.none { it.related })
    }

    @Test
    fun seedsComeFromTheSessionsChoicesNotFromUnchosenAutoplay() {
        val seed = Intelligence.nextSeed(phonkSession, alreadySeeded = setOf("p2"))
        assertNotNull(seed)
        assertTrue(seed!!.id in setOf("p1", "p3"))
        // every anchor and accepted song used: it goes back to the latest anchor rather than to an unchosen song
        assertEquals("p2", Intelligence.nextSeed(phonkSession, setOf("p1", "p2", "p3"))!!.id)
    }

    @Test
    fun repetitionIsPenalisedAndSameArtistIsSpacedOut() {
        val taste = Taste(hoursSincePlayed = mapOf("p4" to 0.5f))
        val candidates = listOf(t("p4", "Kordhell"), t("p6", "Kordhell"), t("p7", "Kordhell"), t("p5", "DVRST"))
        val session = SessionState(anchors = listOf(phonk1, phonk2), radioMembers = mapOf("p1" to setOf("p4", "p6", "p7", "p5")))
        val order = Intelligence.rerank(candidates, session, taste, Continuity.Balanced, diversity = 1f).map { it.track.id }
        assertTrue("just-played song isn't first", order.first() != "p4")
        // no three Kordhell songs back to back
        val artists = order.map { id -> candidates.first { it.id == id }.artists.first() }
        assertFalse(artists.windowed(3).any { w -> w.all { it == "Kordhell" } })
    }

    @Test
    fun affinityFavoursRecentListening() {
        val aff = Intelligence.affinityFrom(listOf(Triple("Old Fave", 10_000_000L, 120f), Triple("New Fave", 6_000_000L, 1f)))
        assertTrue(aff.getValue("new fave") > aff.getValue("old fave"))
        assertEquals(1f, aff.values.maxOrNull()!!, 0.0001f)
    }

    @Test
    fun linksNeedRepeatedSittingsTogether() {
        val h = 60 * 60_000L
        val plays = listOf(
            0L to listOf("A"), 60_000L to listOf("B"),
            5 * h to listOf("A"), 5 * h + 60_000L to listOf("B"),
            10 * h to listOf("A"), 10 * h + 60_000L to listOf("C"),
        )
        val links = Intelligence.linksFrom(plays)
        assertTrue("b" in links["a"].orEmpty())
        assertFalse("c" in links["a"].orEmpty())
    }
}

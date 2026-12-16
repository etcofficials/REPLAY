package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.discord.PresenceActivity
import com.mochyy.mochymusic.discord.PresenceKind
import com.mochyy.mochymusic.etc.listen.ListenInvite
import com.mochyy.mochymusic.etc.listen.ListenMode
import com.mochyy.mochymusic.etc.listen.ListenRepository
import com.mochyy.mochymusic.etc.listen.ListenSession
import com.mochyy.mochymusic.etc.listen.ListenState
import com.mochyy.mochymusic.etc.listen.ListenSync
import com.mochyy.mochymusic.etc.listen.ListenTogether
import com.mochyy.mochymusic.etc.listen.ListenTrack
import com.mochyy.mochymusic.etc.listen.LocalPlayback
import com.mochyy.mochymusic.etc.listen.SyncStep
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// ETC Labs: REPLAY Listen Together ("Listen with me"): syncing, invitations and the Discord button
class ListenTogetherTest {
    private val song = ListenTrack("vid1", "Luxury", "Cheema Y, Gur Sidhu", "Area 51", "https://example.invalid/a.jpg", 194_000)
    private fun state(position: Long, playing: Boolean, at: Long, version: Long = 1, track: ListenTrack? = song) = ListenState(track, position, playing, at, version)

    // ---- where the song is now

    @Test
    fun aPlayingSessionHasMovedOnByTheServerTime() {
        // saved at 30 s when the server's clock read 1 000 000; the phone's clock runs 5 s behind the server's
        val s = state(30_000, playing = true, at = 1_000_000)
        assertEquals(40_000, ListenSync.expectedPosition(s, localNowMs = 1_005_000, clockOffsetMs = 5_000))
    }

    @Test
    fun aPausedSessionStaysWhereItWas() {
        assertEquals(30_000, ListenSync.expectedPosition(state(30_000, playing = false, at = 0), 9_999_999, 0))
    }

    @Test
    fun thePositionNeverPassesTheEndOfTheSong() {
        assertEquals(194_000, ListenSync.expectedPosition(state(190_000, playing = true, at = 0), 60_000, 0))
    }

    // ---- what a guest's player does

    @Test
    fun aGuestOnAnotherSongGetsTheHostsSongAtTheRightPlace() {
        val steps = ListenSync.plan(state(10_000, true, at = 0), LocalPlayback("other", 0, true), localNowMs = 2_000, clockOffsetMs = 0)
        assertEquals(listOf(SyncStep.PlayTrack(song, 12_000, true)), steps)
    }

    @Test
    fun aGuestAlreadyInStepIsLeftAlone() {
        val steps = ListenSync.plan(state(10_000, true, at = 0), LocalPlayback("vid1", 11_200, true), localNowMs = 2_000, clockOffsetMs = 0)
        assertTrue(steps.isEmpty())
    }

    @Test
    fun aGuestWhoDriftedSeeks() {
        val steps = ListenSync.plan(state(10_000, true, at = 0), LocalPlayback("vid1", 30_000, true), localNowMs = 0, clockOffsetMs = 0)
        assertEquals(listOf(SyncStep.Seek(10_000)), steps)
    }

    @Test
    fun hostPausesAndResumes() {
        assertEquals(listOf(SyncStep.Pause), ListenSync.plan(state(10_000, false, at = 0), LocalPlayback("vid1", 10_500, true), 0, 0))
        assertEquals(listOf(SyncStep.Play), ListenSync.plan(state(10_000, true, at = 0), LocalPlayback("vid1", 10_000, false), 0, 0))
    }

    @Test
    fun hostSeeksWhilePaused() {
        assertEquals(listOf(SyncStep.Seek(120_000)), ListenSync.plan(state(120_000, false, at = 0), LocalPlayback("vid1", 10_000, false), 0, 0))
    }

    @Test
    fun aSessionWithoutASongChangesNothing() {
        assertTrue(ListenSync.plan(state(0, false, 0, track = null), LocalPlayback("vid1", 5_000, true), 0, 0).isEmpty())
    }

    @Test
    fun lateMessagesAreIgnored() {
        val applied = state(10_000, true, at = 0, version = 7)
        assertTrue(!ListenSync.isNewer(state(5_000, true, at = 0, version = 6), applied))
        assertTrue(!ListenSync.isNewer(state(5_000, true, at = 0, version = 7), applied))
        assertTrue(ListenSync.isNewer(state(5_000, true, at = 0, version = 8), applied))
        assertTrue(ListenSync.isNewer(applied, null))
    }

    // ---- invitations

    @Test
    fun codesAreReadHoweverTheyAreTyped() {
        assertEquals("ABCDEFGHJK", ListenSync.normalizeCode("abcde-fghjk"))
        assertEquals("ABCDEFGHJK", ListenSync.normalizeCode(" ABCDE FGHJK "))
        assertNull(ListenSync.normalizeCode("ABCDE"))
        // letters that look alike (I, O, 0, 1) are never in a code, so a code with them is a typing mistake
        assertNull(ListenSync.normalizeCode("ABCDEFGHI0"))
        assertEquals("ABCDE-FGHJK", ListenSync.displayCode("ABCDEFGHJK"))
    }

    @Test
    fun invitationLinksAreRecognised() {
        fun code(scheme: String, host: String, path: List<String>, c: String? = null) = ListenSync.codeFromLink(scheme, host, path) { if (it == "c") c else null }
        assertEquals("ABCDEFGHJK", code("replay", "listen", listOf("abcdefghjk")))
        assertEquals("ABCDEFGHJK", code("https", "etcofficials.github.io", listOf("ETC-LABS", "listen"), "ABCDE-FGHJK"))
        // links shared before the site moved from /etc-lab/ still work
        assertEquals("ABCDEFGHJK", code("https", "etcofficials.github.io", listOf("etc-lab", "listen"), "ABCDE-FGHJK"))
        assertNull(code("https", "evil.example", listOf("etc-lab", "listen"), "ABCDEFGHJK"))
        assertNull(code("https", "etcofficials.github.io", listOf("etc-lab", "software"), "ABCDEFGHJK"))
        assertNull(code("replay", "blend", listOf("ABCDEFGHJK")))
        assertEquals("https://etcofficials.github.io/ETC-LABS/listen/?c=ABCDEFGHJK", ListenSync.inviteUrl("ABCDEFGHJK"))
    }

    // ---- the Discord button only when it can really be used

    private fun hosting(open: Boolean = true, shareable: Boolean = true, expiresIn: Long = 3_600_000) = ListenMode.Hosting(
        session = ListenSession("s", "active", true, open, false, false, null, emptyList(), state(0, true, 0), 0, "joined"),
        invite = ListenInvite("ABCDEFGHJK", System.currentTimeMillis() + expiresIn),
        shareable = shareable,
    )

    @Test
    fun theButtonAppearsOnlyWhileHostingAndPlayingAShareableSong() {
        assertEquals(ListenSync.inviteUrl("ABCDEFGHJK"), ListenTogether.inviteUrlFor(hosting(), allowed = true, playing = true))
        assertNull("not hosting", ListenTogether.inviteUrlFor(null, allowed = true, playing = true))
        assertNull("privacy setting off", ListenTogether.inviteUrlFor(hosting(), allowed = false, playing = true))
        assertNull("not playing", ListenTogether.inviteUrlFor(hosting(), allowed = true, playing = false))
        assertNull("invitations closed", ListenTogether.inviteUrlFor(hosting(open = false), allowed = true, playing = true))
        assertNull("a song from the phone's files", ListenTogether.inviteUrlFor(hosting(shareable = false), allowed = true, playing = true))
        assertNull("expired invitation", ListenTogether.inviteUrlFor(hosting(expiresIn = -1), allowed = true, playing = true))
    }

    @Test
    fun theButtonGoesFirstAndDiscordStillGetsAtMostTwo() {
        val base = PresenceActivity(
            kind = PresenceKind.entries.first(), name = "REPLAY", details = "Luxury", detailsUrl = null, state = "Cheema Y",
            largeImage = null, largeText = null, smallImage = null, smallText = null, startMs = null, endMs = null,
            buttons = listOf(PresenceActivity.Link("Open song", "https://a.example"), PresenceActivity.Link("Get REPLAY", "https://b.example")),
        )
        val with = base.withListenButton("https://etcofficials.github.io/ETC-LABS/listen/?c=ABCDEFGHJK", "Listen with me")
        assertEquals(listOf("Listen with me", "Open song"), with.buttons.map { it.label })
        assertEquals(base, base.withListenButton(null, "Listen with me"))
    }

    // ---- reading the server's replies

    @Test
    fun aSessionReplyIsReadWithTheServerClockOffset() {
        val json = JSONObject(
            """{"session_id":"s1","status":"active","is_host":false,"invitations_open":true,"require_approval":false,
            "guests_can_control":false,"track":{"id":"vid1","title":"Luxury","artist":"Cheema Y","album":null,"artwork":null,"duration_ms":194000},
            "position_ms":30000,"playing":true,"state_at":"2026-12-14T12:00:00+00:00","state_version":4,
            "server_now":"2026-12-14T12:00:10+00:00","host":{"username":"etcofficials","avatar_url":null},
            "members":[{"user_id":null,"username":"etcofficials","avatar_url":null,"role":"host","status":"joined"}],"my_status":"joined"}""",
        )
        val serverNow = java.time.Instant.parse("2026-12-14T12:00:10Z").toEpochMilli()
        // the phone's clock reads 3 s less than the server's at the middle of the round trip
        val s = ListenRepository.sessionOf(json, sentAtMs = serverNow - 3_000 - 100, receivedAtMs = serverNow - 3_000 + 100)
        assertEquals(3_000, s.clockOffsetMs)
        assertEquals("Luxury", s.state.track?.title)
        assertEquals(4, s.state.version)
        assertEquals("etcofficials", s.host?.username)
        // and so the song, playing since 30 s at 12:00:00, is at 40 s now
        assertEquals(40_000, ListenSync.expectedPosition(s.state, serverNow - 3_000, s.clockOffsetMs))
    }

    @Test
    fun realtimeTimestampsInPostgresFormatAreRead() {
        assertEquals(java.time.Instant.parse("2026-12-14T12:00:00.123Z").toEpochMilli(), ListenRepository.parseTime("2026-12-14T12:00:00.123+00:00"))
        assertEquals(java.time.Instant.parse("2026-12-14T12:00:00.5Z").toEpochMilli(), ListenRepository.parseTime("2026-12-14 12:00:00.5+00"))
        assertEquals(0L, ListenRepository.parseTime("not a time"))
    }
}

package com.etclabs.replay.desktop

import com.etclabs.replay.desktop.data.ListenSync
import com.etclabs.replay.desktop.data.ListenState
import com.etclabs.replay.desktop.data.ListenTrack
import com.etclabs.replay.desktop.data.Play
import com.etclabs.replay.desktop.data.Recap
import com.etclabs.replay.desktop.data.Recommend
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.data.Updates
import com.etclabs.replay.desktop.data.WinRelease
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// ETC Labs: the Windows app's own rules: updates (versions, Windows-only packages, checksums), the recap's thresholds,
// suggestions without repeats, and invitation codes
class DesktopLogicTest {
    private fun rel(code: Int, url: String = "https://github.com/etcofficials/REPLAY/releases/download/windows-v1/REPLAY-setup.exe", name: String = "REPLAY-setup.exe", sha: String = "a".repeat(64), channel: String = "stable") =
        WinRelease("v$code", code, channel, "", "", name, url, 100, sha, 0, false, "windows-v$code")

    @Test
    fun versionsCompareAsNumbers() {
        assertEquals(10100, Updates.codeOf("1.1.0"))
        assertTrue(Updates.codeOf("1.10.0") > Updates.codeOf("1.9.9"))
        assertEquals(0, Updates.codeOf("nonsense"))
        // 2.0 is newer than every published 1.x, and its two spellings are the same version
        assertTrue(Updates.codeOf("2.0") > Updates.codeOf("1.2.0"))
        assertEquals(Updates.codeOf("2.0.0"), Updates.codeOf("2.0"))
        assertEquals("2.0", Updates.shownVersion("2.0.0"))
        assertEquals("2.0.1", Updates.shownVersion("2.0.1"))
    }

    @Test
    fun onlyNewerOfficialWindowsInstallersAreOffered() {
        assertNull(Updates.pick(listOf(rel(10000)), installed = 10000, beta = false), "the same version is never offered")
        assertNull(Updates.pick(listOf(rel(9000)), installed = 10000, beta = false), "an older version is never offered (no downgrade)")
        assertNull(Updates.pick(listOf(rel(20000, url = "https://evil.example/REPLAY-setup.exe")), 10000, false), "only the official release address")
        assertNull(Updates.pick(listOf(rel(20000, name = "REPLAY-final.apk")), 10000, false), "an Android APK is never offered on Windows")
        assertNull(Updates.pick(listOf(rel(20000, sha = "xyz")), 10000, false), "a release without a proper checksum is skipped")
        assertNull(Updates.pick(listOf(rel(20000, channel = "beta")), 10000, beta = false), "beta only when asked for")
        assertEquals(30000, Updates.pick(listOf(rel(20000), rel(30000)), 10000, false)?.versionCode)
    }

    @Test
    fun metadataForAnotherPlatformIsRejected() {
        val android = """{"platform":"android","versionName":"2.0.0","installer":{"name":"a.exe","url":"u","size":1,"sha256":"b"}}"""
        assertNull(Updates.parse(android, "windows-v2"))
        val windows = """{"platform":"windows","versionName":"2.0.0","critical":true,"installer":{"name":"a.exe","url":"u","size":1,"sha256":"B"}}"""
        val r = assertNotNull(Updates.parse(windows, "windows-v2"))
        assertEquals(20000, r.versionCode)
        assertTrue(r.critical)
        assertEquals("b", r.sha256)
    }

    @Test
    fun thePublishedTwoPointZeroIsOfferedToEveryEarlierVersion() {
        // the file published for Windows, read by the app's own update rules
        var dir: java.io.File? = java.io.File("").absoluteFile
        while (dir != null && !java.io.File(dir, "releases/2.0/replay-windows-update.json").isFile) dir = dir.parentFile
        val r = assertNotNull(Updates.parse(java.io.File(assertNotNull(dir), "releases/2.0/replay-windows-update.json").readText(), "windows-v2.0"))
        for (old in listOf("1.0.0", "1.1.0", "1.2.0")) assertEquals("2.0", Updates.pick(listOf(r), Updates.codeOf(old), beta = false)?.versionName, "from $old")
        assertNull(Updates.pick(listOf(r), Updates.codeOf("2.0.0"), beta = false), "2.0 is never offered to itself")
        assertEquals("https://github.com/etcofficials/REPLAY/releases/download/v2.0/REPLAY-2.0-windows-x64-setup.exe", r.installerUrl)
        assertEquals(6, Updates.whatsNew(r.notes).lines().size)
    }

    @Test
    fun invitationCodesComeFromCodesAndLinks() {
        assertEquals("ABCDE23456", ListenSync.normalizeCode("abcde-23456"))
        assertEquals("ABCDE23456", ListenSync.normalizeCode("https://etcofficials.github.io/etc-lab/listen/?c=ABCDE23456"))
        assertEquals("ABCDE23456", ListenSync.normalizeCode("https://etcofficials.github.io/ETC-LABS/listen/?c=ABCDE23456"))
        assertEquals("ABCDE23456", ListenSync.normalizeCode("replay://listen/ABCDE23456"))
        assertNull(ListenSync.normalizeCode("ABC"))
        assertNull(ListenSync.normalizeCode("ABCDE1O0IL"), "letters that look alike aren't in codes")
    }

    @Test
    fun guestPositionFollowsTheServerClock() {
        val track = ListenTrack("x", "t", "a", null, null, 200_000)
        val playing = ListenState(track, 10_000, true, stateAtMs = 1_000_000, version = 1)
        assertEquals(15_000, ListenSync.expectedPosition(playing, localNowMs = 1_005_000, clockOffsetMs = 0))
        assertEquals(10_000, ListenSync.expectedPosition(playing.copy(playing = false), 1_005_000, 0))
        assertEquals(200_000, ListenSync.expectedPosition(playing, 9_000_000, 0), "never past the end of the song")
    }

    private val zone = ZoneId.of("UTC")
    private fun song(i: Int) = Song("s$i", "Song $i", listOf(null to "Artist ${(i - 1) % 6 + 1}"), 180, null)
    private fun play(i: Int, day: Int, hour: Int = 10, ms: Long = 180_000) =
        Play(song(i), LocalDateTime.of(2026, 12, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), ms)

    @Test
    fun recapNeedsEnoughRealListening() {
        val now = LocalDateTime.of(2026, 12, 20, 12, 0)
        val plenty = (1..12).flatMap { s -> (1..3).map { d -> play(s, d + s % 3, hour = 8 + d) } }
        val r = assertNotNull(Recap.compute(plenty, now, zone))
        assertEquals(36, r.plays)
        assertEquals(6, r.artists)
        assertTrue(!r.isFinal)
        assertNull(Recap.compute(plenty.take(10), now, zone), "too few listens: no recap")
        assertNull(Recap.compute(plenty.map { it.copy(playMs = 5_000) }, now, zone), "skips aren't listens")
        assertNull(Recap.compute(plenty, LocalDateTime.of(2026, 11, 20, 12, 0), zone), "no recap before December")
    }

    @Test
    fun suggestionsLeaveOutWhatIsKnownAndSpreadArtists() {
        val candidates = (1..10).map { Song("c$it", "C$it", listOf(null to if (it <= 5) "Same" else "Other $it"), 200, null) }
        val out = Recommend.filter(candidates, heardOften = setOf("c6"), liked = setOf("c7"))
        assertTrue(out.none { it.id == "c6" || it.id == "c7" })
        assertTrue(out.count { it.artist == "Same" } <= 2)
    }
}

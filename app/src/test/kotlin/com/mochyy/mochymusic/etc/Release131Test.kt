package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.account.AccountSpaces
import com.mochyy.mochymusic.etc.intel.Script
import com.mochyy.mochymusic.etc.intel.SessionCoherence
import com.mochyy.mochymusic.etc.intel.TrackSignal
import com.mochyy.mochymusic.etc.update.ReleaseProblem
import com.mochyy.mochymusic.etc.update.ReplayRelease
import com.mochyy.mochymusic.etc.update.ReplayUpdates
import com.mochyy.mochymusic.playback.TrackGap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// ETC Labs: REPLAY 1.4 fixes: the silence between songs, account isolation, session-true autoplay, in-app updates
class Release131Test {

    // ---- bug 1: one song at a time, 2 s apart

    @Test
    fun aNewSongWaitsTwoSecondsAfterTheLastOneHeard() {
        assertEquals(2_000L, TrackGap.holdMs(nowMs = 10_000, song = "b", lastHeardSong = "a", lastHeardEndMs = 10_000))
        assertEquals(500L, TrackGap.holdMs(nowMs = 11_500, song = "b", lastHeardSong = "a", lastHeardEndMs = 10_000))
        assertEquals(0L, TrackGap.holdMs(nowMs = 12_000, song = "b", lastHeardSong = "a", lastHeardEndMs = 10_000))
    }

    @Test
    fun rapidSkipsCountFromTheLastSongHeard() {
        // a → (Next) b, never heard → (Next) c, 0.6 s later: c still waits out the rest of a's gap, one gap in all
        assertEquals(1_400L, TrackGap.holdMs(nowMs = 10_600, song = "c", lastHeardSong = "a", lastHeardEndMs = 10_000))
    }

    @Test
    fun theSameSongOrTheFirstSongNeverWaits() {
        assertEquals(0L, TrackGap.holdMs(10_000, song = "a", lastHeardSong = "a", lastHeardEndMs = 10_000))
        assertEquals(0L, TrackGap.holdMs(10_000, song = "a", lastHeardSong = null, lastHeardEndMs = 0))
    }

    @Test
    fun theEngineNeverUsesASecondPlayer() {
        val src = projectFile("app/src/main/kotlin/com/mochyy/mochymusic/playback/MusicService.kt").readText()
        assertTrue(src.contains("const val StrictTrackGaps = true"))
        assertTrue("blend skips are off", src.contains("!StrictTrackGaps && skipBlend"))
        assertTrue("songs stop at their end", src.contains("player.pauseAtEndOfMediaItems = true"))
    }

    // ---- bug 2: each account's own data

    @Test
    fun eachAccountHasItsOwnLibrary() {
        assertEquals("mochy.db", AccountSpaces.databaseFor("user-a", defaultOwner = "user-a"))
        val b = AccountSpaces.databaseFor("user-b", defaultOwner = "user-a")
        val guest = AccountSpaces.databaseFor(AccountSpaces.Guest, defaultOwner = "user-a")
        assertNotEquals("mochy.db", b)
        assertNotEquals(b, guest)
        assertEquals(b, AccountSpaces.databaseFor("user-b", defaultOwner = "user-a"))
        assertFalse("no account id in file names", b.contains("user-b"))
    }

    @Test
    fun everyPersonalSettingFollowsItsAccount() {
        val keys = listOf(
            com.mochyy.mochymusic.constants.UsernameKey, com.mochyy.mochymusic.constants.ProfilePicUriKey,
            com.mochyy.mochymusic.constants.InnerTubeCookieKey, com.mochyy.mochymusic.constants.AccountNameKey,
            com.mochyy.mochymusic.constants.LastFMSessionKey, com.mochyy.mochymusic.constants.ListenBrainzTokenKey,
            com.mochyy.mochymusic.constants.DiscordAccessTokenKey, com.mochyy.mochymusic.constants.DiscordProfileKey,
        )
        keys.forEach { assertTrue("${it.name} belongs to the account", it.name in AccountSpaces.UserKeyNames) }
        assertTrue("etc_cloud" in AccountSpaces.UserPrefsFiles)
    }

    // ---- bug 3: autoplay stays with the session

    private fun t(title: String, vararg artists: String) = TrackSignal(id = title, title = title, artists = artists.toList())

    @Test
    fun scriptsAreRecognised() {
        assertEquals(Script.Tamil, SessionCoherence.scriptOf("ஆசை அத்தான்"))
        assertEquals(Script.Gurmukhi, SessionCoherence.scriptOf("ਪਿਆਰ"))
        assertEquals(Script.Devanagari, SessionCoherence.scriptOf("तुम ही हो"))
        assertEquals(Script.Latin, SessionCoherence.scriptOf("Luxury"))
        assertEquals(Script.None, SessionCoherence.scriptOf("1999 !!"))
    }

    @Test
    fun aTamilSongDoesNotEnterAPunjabiScriptSession() {
        val session = List(6) { t("ਗੀਤ $it", "Artist$it") }
        val script = SessionCoherence.sessionScript(session)
        assertEquals(Script.Gurmukhi, script)
        assertFalse(SessionCoherence.fits(t("ஆசை அத்தான்", "Other"), script, emptySet()))
        assertTrue("Latin-titled songs still fit", SessionCoherence.fits(t("Luxury", "Cheema Y"), script, emptySet()))
        assertTrue("the session's artists always fit", SessionCoherence.fits(t("ஆசை", "Artist1"), script, setOf("artist1")))
    }

    @Test
    fun aDeliberateChangeOfDirectionTakesOver() {
        val punjabi = List(8) { t("ਗੀਤ $it", "P$it") }
        val hindi = List(8) { t("गीत $it", "H$it") }
        assertEquals(Script.Devanagari, SessionCoherence.sessionScript(punjabi.take(2) + hindi))
        assertNull("a session that alternates holds no script", SessionCoherence.sessionScript(punjabi.take(4).zip(hindi.take(4)).flatMap { listOf(it.first, it.second) }))
    }

    @Test
    fun incompleteMetadataIsNeverQueuedAutomatically() {
        assertFalse(SessionCoherence.fits(TrackSignal(id = "x", title = "", artists = listOf("A")), null, emptySet()))
        assertFalse(SessionCoherence.fits(TrackSignal(id = "x", title = "Song", artists = emptyList()), null, emptySet()))
    }

    @Test
    fun theLibrarySourceNoLongerAddsAnyRecentSong() {
        val src = projectFile("app/src/main/kotlin/com/mochyy/mochymusic/playback/queues/QueueRecommendations.kt").readText()
        assertFalse(src.contains("recent.shuffled()"))
    }

    // ---- in-app updates

    private val cert = "a".repeat(64)
    private fun release(
        code: Int = 90, url: String = "https://github.com/etcofficials/REPLAY/releases/download/android-v1.5.0/REPLAY-final.apk",
        name: String = "REPLAY-final.apk", channel: String = "stable", minSdk: Int = 24, pkg: String = "com.etclabs.replay",
        sha: String = "b".repeat(64), signer: String = cert, size: Long = 40_000_000,
    ) = ReplayRelease(code, "1.5.0", channel, "REPLAY 1.5.0", "notes", name, url, size, sha, minSdk, "2026-12-20", pkg, signer, "android-v1.5.0")

    private fun problem(r: ReplayRelease) = ReplayUpdates.problemWith(r, installedCode = 84, sdk = 29, installedCert = cert, packageName = "com.etclabs.replay")

    @Test
    fun aGoodNewerReleaseIsOffered() = assertNull(problem(release()))

    @Test
    fun releasesThatMustNotBeInstalledAreRejected() {
        assertEquals(ReleaseProblem.NotNewer, problem(release(code = 84)))
        assertEquals(ReleaseProblem.NotNewer, problem(release(code = 80)))
        assertEquals(ReleaseProblem.WrongPackage, problem(release(pkg = "com.evil.app")))
        assertEquals(ReleaseProblem.TooNewForAndroid, problem(release(minSdk = 34)))
        assertEquals(ReleaseProblem.UntrustedUrl, problem(release(url = "https://evil.example/REPLAY-final.apk")))
        assertEquals(ReleaseProblem.UntrustedUrl, problem(release(url = "https://github.com/someone/REPLAY/releases/download/x/REPLAY-final.apk")))
        assertEquals(ReleaseProblem.UntrustedUrl, problem(release(url = "https://github.com/etcofficials/REPLAY/releases/download/../../x/REPLAY-final.apk")))
        assertEquals(ReleaseProblem.BadChecksumFormat, problem(release(sha = "not-a-hash")))
        assertEquals(ReleaseProblem.WrongSigner, problem(release(signer = "c".repeat(64))))
        assertEquals(ReleaseProblem.BadSize, problem(release(size = 0)))
    }

    @Test
    fun stableUsersAreNotOfferedBetas() {
        val beta = release(code = 95, channel = "beta")
        val stable = release(code = 90)
        assertEquals(90, ReplayUpdates.pickRelease(listOf(beta, stable), 84, 29, cert, "com.etclabs.replay", betaChannel = false)?.versionCode)
        assertEquals(95, ReplayUpdates.pickRelease(listOf(beta, stable), 84, 29, cert, "com.etclabs.replay", betaChannel = true)?.versionCode)
        assertNull(ReplayUpdates.pickRelease(listOf(release(code = 84)), 84, 29, cert, "com.etclabs.replay", betaChannel = false))
    }

    @Test
    fun metadataIsReadAndBrokenMetadataIgnored() {
        val json = """{"versionCode":90,"versionName":"1.5.0","channel":"stable","packageName":"com.etclabs.replay","minSdk":24,
            "signingCertSha256":"${cert.uppercase()}","publishedAt":"2026-12-20","notes":"Fixes",
            "apk":{"name":"REPLAY-final.apk","url":"https://github.com/etcofficials/REPLAY/releases/download/android-v1.5.0/REPLAY-final.apk","size":41000000,"sha256":"${"B".repeat(64)}"}}"""
        val r = ReplayUpdates.parseMetadata(json, "android-v1.5.0")!!
        assertEquals(90, r.versionCode)
        assertEquals("b".repeat(64), r.sha256)
        assertEquals(cert, r.signingCertSha256)
        assertNull(ReplayUpdates.parseMetadata("{not json", "t"))
        assertNull(ReplayUpdates.parseMetadata("""{"versionCode":90}""", "t"))
    }

    @Test
    fun checksumsAreComputedOverTheWholeFile() {
        val f = File.createTempFile("replay", ".bin").apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", ReplayUpdates.sha256Of(f))
    }

    private fun projectFile(rel: String): File {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/kotlin").isDirectory }
        return File(root, rel)
    }
}

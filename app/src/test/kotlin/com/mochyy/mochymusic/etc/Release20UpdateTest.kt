package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.etc.update.ReleaseProblem
import com.mochyy.mochymusic.etc.update.ReplayUpdates
import com.mochyy.mochymusic.etc.update.whatsNew
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// REPLAY 2.0: the update file published for Android (releases/2.0/replay-update.json), read by the app's own update rules
class Release20UpdateTest {
    private val release = ReplayUpdates.parseMetadata(file("releases/2.0/replay-update.json").readText(), "android-v2.0")!!
    private val cert = "5f191730da61a9911ac43008dddf8715f4756540965e72f18516529d7c54078f"

    private fun offered(installed: Int, sdk: Int = 29, signer: String = cert) =
        ReplayUpdates.pickRelease(listOf(release), installed, sdk, signer, "com.etclabs.replay", betaChannel = false)

    @Test
    fun everyEarlierStableVersionIsOfferedTwoPointZero() {
        // 1.4.0, 1.4.1, 1.5.0, 1.5.1, 1.6.0, 1.6.1, 1.6.2
        for (code in listOf(84, 85, 86, 87, 88, 89, 90)) assertEquals("from version code $code", 100, offered(code)?.versionCode)
        assertEquals("2.0", release.versionName)
        assertFalse(release.critical)
    }

    @Test
    fun itIsNeverOfferedToItselfToOldPhonesOrToAnotherSigner() {
        assertNull(offered(100))
        assertNull(offered(90, sdk = 23))
        assertNull(offered(90, signer = "0".repeat(64)))
        assertEquals(ReleaseProblem.NotNewer, ReplayUpdates.problemWith(release, 100, 29, cert, "com.etclabs.replay"))
    }

    @Test
    fun theDownloadIsTheOfficialReleaseFile() {
        assertEquals("https://github.com/etcofficials/REPLAY/releases/download/v2.0/REPLAY-2.0-android-arm64.apk", release.apkUrl)
        assertTrue(ReplayUpdates.isOfficialDownload(release.apkUrl))
    }

    @Test
    fun thePopUpShowsSixShortPointsAndNoUpdatingSteps() {
        val lines = whatsNew(release.notes).lines()
        assertEquals(6, lines.size)
        assertTrue(lines.all { it.startsWith("\u2022 ") && it.length <= 115 && "**" !in it })
        assertNotNull(lines.find { "Your Mixes" in it })
        assertNull(lines.find { "sign-in" in it })
    }

    @Test
    fun theNotesLeaveRoomForTheInstallButton() {
        // the update page prints the notes as they are, above the progress and "Install update"
        assertTrue("${release.notes.length} characters", release.notes.length <= 450)
        assertTrue("**" !in release.notes)
    }

    private fun file(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) { File(dir, rel).takeIf { it.isFile }?.let { return it }; dir = dir.parentFile }
        error("$rel not found")
    }
}

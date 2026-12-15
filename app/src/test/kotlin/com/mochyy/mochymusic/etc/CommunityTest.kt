package com.mochyy.mochymusic.etc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// ETC Labs: the community and support details are exactly the official ones, kept in one place
class CommunityTest {
    @Test
    fun theOfficialDetailsAreExact() {
        assertEquals("https://discord.gg/dBdV8BDQQB", EtcBrand.DiscordInviteUrl)
        assertEquals("etcofficials28@gmail.com", EtcBrand.ContactEmail)
        assertEquals("https://www.instagram.com/etcofficials?bqrl=MWw0N3RydTVxemR1Mw==", EtcBrand.InstagramUrl)
    }

    @Test
    fun theDetailsLiveInOnePlaceAndTheScreenUsesThem() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/kotlin").isDirectory }
        val src = File(root, "app/src/main/kotlin")
        val offenders = src.walkTopDown().filter { it.extension == "kt" && it.name != "EtcBrand.kt" }
            .filter { it.readText().let { t -> t.contains("dBdV8BDQQB") || t.contains("etcofficials28@gmail.com") } }.map { it.name }.toList()
        assertTrue("addresses hard-coded outside EtcBrand: $offenders", offenders.isEmpty())
        val screen = File(src, "com/mochyy/mochymusic/etc/settings/CommunityScreen.kt").readText()
        assertTrue(screen.contains("EtcBrand.DiscordInviteUrl") && screen.contains("EtcBrand.ContactEmail") && screen.contains("EtcBrand.InstagramUrl"))
    }

    @Test
    fun theInstagramLinkMatchesTheEtcLabsSite() {
        val site = File("G:/ETC-LAB/scripts/build.mjs")
        if (site.exists()) assertTrue(site.readText().contains(EtcBrand.InstagramUrl))
    }
}

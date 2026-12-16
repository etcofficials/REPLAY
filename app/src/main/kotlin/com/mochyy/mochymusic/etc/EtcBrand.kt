// EtcBrand.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.BuildConfig

/** REPLAY's identity and the links it may point at, all set per build from local.properties so nothing is made up. */
object EtcBrand {
    const val AppName = "REPLAY"
    const val Developer = "ETC Labs"
    const val Tagline = "Your music. Your moment."

    /** the project REPLAY was forked from, always credited */
    const val UpstreamName = "Mochy Music"
    const val UpstreamUrl = "https://github.com/realidkroo/mochy-music"

    /** REPLAY's website, or null until ETC_WEBSITE_URL is set */
    val websiteUrl: String? = BuildConfig.ETC_WEBSITE_URL.takeIf { it.startsWith("https://") }

    /** where REPLAY's own source lives (GPL-3.0 asks for it next to every binary), or null until ETC_SOURCE_URL is set */
    val sourceUrl: String? = BuildConfig.ETC_SOURCE_URL.takeIf { it.startsWith("https://") }

    /** the official REPLAY download page: where anyone without REPLAY lands from a Discord status */
    const val DownloadPageUrl = "https://etcofficials.github.io/ETC-LABS/software/replay/"

    /** the page an "Open REPLAY" link goes to: the website, else the source, else nothing rather than a guess */
    val homeUrl: String? get() = websiteUrl ?: sourceUrl

    /** REPLAY's community (a Discord invite or forum), or null until ETC_COMMUNITY_URL is set; the profile's community banner hides without it */
    val communityUrl: String? = BuildConfig.ETC_COMMUNITY_URL.takeIf { it.startsWith("https://") }

    /** the bundled essentials pack's id, and the name REPLAY shows for it (its signed manifest says "Mochy Essentials Pack"; its author, ryukeicii, is still credited) */
    const val EssentialsPackId = "mochy.essentials"
    const val EssentialsName = "REPLAY Essentials"

    fun packName(packId: String, raw: String): String = if (packId == EssentialsPackId) EssentialsName else raw

    /** ETC Labs' official contact details, shown under "Connect with ETC Labs" on the profile page */
    const val ContactEmail = "etcofficials28@gmail.com"
    const val InstagramHandle = "@etcofficials"
    const val InstagramUrl = "https://www.instagram.com/etcofficials?bqrl=MWw0N3RydTVxemR1Mw=="

    /** the official ETC Labs Discord community (REPLAY updates, announcements, previews, feedback) */
    const val DiscordInviteUrl = "https://discord.gg/dBdV8BDQQB"

    /** a public folder holding replay.png and the status pictures from assets/discord/v1, or null */
    val discordAssetsBase: String? = BuildConfig.ETC_DISCORD_ASSETS_BASE.trimEnd('/').takeIf { it.startsWith("https://") }
}

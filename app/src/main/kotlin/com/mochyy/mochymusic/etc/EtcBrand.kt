// EtcBrand.kt
// ETC Labs addition. ETC Music is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc

import com.mochyy.mochymusic.BuildConfig

/** ETC Music's identity and the links it may point at, all set per build from local.properties so nothing is made up. */
object EtcBrand {
    const val AppName = "ETC Music"
    const val Developer = "ETC Labs"

    /** the project ETC Music was forked from, always credited */
    const val UpstreamName = "Mochy Music"
    const val UpstreamUrl = "https://github.com/realidkroo/mochy-music"

    /** ETC Music's website, or null until ETC_WEBSITE_URL is set */
    val websiteUrl: String? = BuildConfig.ETC_WEBSITE_URL.takeIf { it.startsWith("https://") }

    /** where ETC Music's own source lives (GPL-3.0 asks for it next to every binary), or null until ETC_SOURCE_URL is set */
    val sourceUrl: String? = BuildConfig.ETC_SOURCE_URL.takeIf { it.startsWith("https://") }

    /** the page an "Open ETC Music" link goes to: the website, else the source, else nothing rather than a guess */
    val homeUrl: String? get() = websiteUrl ?: sourceUrl

    /** a public folder holding etc-music.png and the status pictures from assets/discord/v1, or null */
    val discordAssetsBase: String? = BuildConfig.ETC_DISCORD_ASSETS_BASE.trimEnd('/').takeIf { it.startsWith("https://") }
}

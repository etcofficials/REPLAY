// Saavn.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

/** a song or album from JioSaavn's public catalogue: what it is, who made it, its cover, language and release date */
data class SaavnItem(
    val id: String,
    val title: String,
    val artist: String,
    val artwork: String?,
    val language: String?,
    val released: LocalDate?,
    val album: Boolean,
) {
    /** the words the playable catalogue finds it with */
    val query: String get() = "$title $artist".trim()
}

/**
 * JioSaavn's public catalogue, for the things only it knows reliably: what's newly released in each language (with
 * real release dates), what's trending in each language, and what people are searching for. Nothing is played from
 * JioSaavn: a song picked here is found in REPLAY's own catalogue and played from there.
 */
object Saavn {
    private const val Base = "https://www.jiosaavn.com/api.php?_format=json&_marker=0&api_version=4&ctx=web6dot0"

    private fun get(call: String, language: String? = null): String? = runCatching {
        val conn = (URL("$Base&$call").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "Mozilla/5.0")
            if (language != null) setRequestProperty("Cookie", "L=" + URLEncoder.encode(language, "UTF-8"))
        }
        try { if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null } finally { conn.disconnect() }
    }.getOrNull()

    private fun clean(s: String) = s.replace("&quot;", "\"").replace("&amp;", "&").replace("&#039;", "'").trim()

    private fun item(o: JSONObject): SaavnItem? {
        val title = clean(o.optString("title")).ifBlank { return null }
        val info = o.optJSONObject("more_info")
        val primary = info?.optJSONObject("artistMap")?.optJSONArray("primary_artists")
        val artist = (0 until (primary?.length() ?: 0)).mapNotNull { primary?.optJSONObject(it)?.optString("name")?.let(::clean) }.take(2).joinToString(", ")
            .ifBlank { clean(info?.optString("music").orEmpty()).ifBlank { clean(o.optString("subtitle")).substringBefore(" - ") } }
        val date = (info?.optString("release_date")?.takeIf { it.length >= 10 } ?: o.optString("release_date").takeIf { it.length >= 10 })
            ?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        val art = o.optString("image").takeIf { it.startsWith("http") }?.replace("150x150", "500x500")?.replace("50x50", "500x500")
        return SaavnItem(o.optString("id"), title, artist, art, Languages.normalize(o.optString("language")), date, o.optString("type") == "album")
    }

    private fun items(raw: String?): List<SaavnItem> {
        if (raw == null) return emptyList()
        val arr: JSONArray = runCatching { JSONArray(raw) }.getOrNull()
            ?: runCatching { JSONObject(raw).optJSONArray("data") ?: JSONObject(raw).optJSONArray("results") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::item) }
    }

    /** the newest releases in [language], newest first (real release dates; nothing older than [days] days) */
    fun newReleases(language: String, n: Int = 40, days: Long = 75): List<SaavnItem> {
        val cutoff = LocalDate.now().minusDays(days)
        return items(get("__call=content.getAlbums&n=$n&p=1", language))
            .filter { it.released != null && !it.released.isBefore(cutoff) && !it.released.isAfter(LocalDate.now().plusDays(1)) }
            .sortedByDescending { it.released }
    }

    /** what's trending in [language] on JioSaavn now */
    fun trending(language: String): List<SaavnItem> =
        items(get("__call=content.getTrending&entity_type=song&entity_language=" + URLEncoder.encode(language, "UTF-8"))).filter { !it.album }

    /** what people are searching for now (titles only) */
    fun topSearches(): List<String> = runCatching {
        val arr = JSONArray(get("__call=content.getTopSearches") ?: return emptyList())
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("title")?.let(::clean)?.takeIf { t -> t.isNotBlank() } }.distinct()
    }.getOrDefault(emptyList())
}

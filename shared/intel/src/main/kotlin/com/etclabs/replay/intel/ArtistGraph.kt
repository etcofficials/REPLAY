// ArtistGraph.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Which artists are close to which, from more than one source, so no single provider decides what anyone hears:
 * - ListenBrainz (MetaBrainz, open CC0 data): artists people listen to in the same sessions, a collaborative signal
 *   from real listening; it needs the artist's MusicBrainz id, looked up once (MusicBrainz, one request a second).
 * - Deezer's public catalogue: its related artists, a second, independent view.
 * Each source's list is turned into scores (higher near the top); an artist both sources name scores more than one
 * only one names. Answers are kept for two weeks, so each artist is asked about rarely; when a source doesn't answer,
 * the other still counts, and when neither does, REPLAY's recommendations carry on from listening alone.
 *
 * Supporting evidence only: what's recommended, in which language and how it's ranked stays REPLAY's own decision
 * (see [MixEngine]).
 */
class ArtistGraph(private val store: KeyValueStore, private val http: (String, Map<String, String>) -> String? = ::get) {
    private val mbGate = Mutex()
    @Volatile private var lastMb = 0L

    /** artists close to [artist], best first, with a score (about 0..2: 2 when both sources rank one first) */
    suspend fun similar(artist: String): List<Pair<String, Double>> = withContext(IntelDispatchers.io) {
        val key = "g:" + Languages.keyOf(artist)
        cached(key)?.let { return@withContext it }
        val scores = HashMap<String, Pair<String, Double>>()
        fun add(list: List<String>, weight: Double) = list.forEachIndexed { i, name ->
            val k = Languages.keyOf(name)
            if (k.isBlank() || k == Languages.keyOf(artist)) return@forEachIndexed
            val s = weight * (1.0 - i.toDouble() / (list.size + 1))
            scores[k] = name to ((scores[k]?.second ?: 0.0) + s)
        }
        coroutineScope {
            val lb = async { withTimeoutOrNull(12_000) { runCatching { listenBrainz(artist) }.getOrNull() }.orEmpty() }
            val dz = async { withTimeoutOrNull(8_000) { runCatching { deezer(artist) }.getOrNull() }.orEmpty() }
            add(lb.await().take(40), 1.0)
            add(dz.await().take(25), 1.0)
        }
        val out = scores.values.sortedByDescending { it.second }.take(40)
        if (out.isNotEmpty()) save(key, out)
        out
    }

    /** the closest artists to all of [artists] together, weighted by how much this person plays each ([weights]) */
    suspend fun around(artists: List<String>, weights: Map<String, Double>, exclude: Set<String>, limit: Int = 30): List<Pair<String, Double>> {
        val total = HashMap<String, Pair<String, Double>>()
        // all the artists at once (MusicBrainz's one-a-second rule is kept inside)
        val lists = coroutineScope { artists.map { a -> async { a to runCatching { similar(a) }.getOrDefault(emptyList()) } }.map { it.await() } }
        for ((a, list) in lists) {
            val w = weights[Languages.keyOf(a)] ?: 1.0
            list.forEach { (name, s) ->
                val k = Languages.keyOf(name)
                if (k in exclude) return@forEach
                total[k] = name to ((total[k]?.second ?: 0.0) + s * w)
            }
        }
        return total.values.sortedByDescending { it.second }.take(limit)
    }

    /** a real picture of [artist] from Deezer's public catalogue (its 500 px one), kept for a month; null when none */
    suspend fun picture(artist: String): String? = withContext(IntelDispatchers.io) {
        val key = "pic:" + Languages.keyOf(artist)
        store.get(key)?.let { v -> val (at, url) = v.substringBefore(' ') to v.substringAfter(' ', ""); if (System.currentTimeMillis() - (at.toLongOrNull() ?: 0) < 30 * 86_400_000L) return@withContext url.ifBlank { null } }
        val found = http("https://api.deezer.com/search/artist?limit=3&q=" + URLEncoder.encode(artist, "UTF-8"), emptyMap()) ?: return@withContext null
        val arr = runCatching { JSONObject(found).optJSONArray("data") }.getOrNull()
        val match = (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optJSONObject(it) }.firstOrNull { Languages.keyOf(it.optString("name")) == Languages.keyOf(artist) }
        // Deezer's placeholder for artists without a photo has an empty hash in its address: treated as no picture
        val url = match?.optString("picture_big")?.takeIf { it.startsWith("http") && !it.contains("/artist//") }
        store.put(mapOf(key to "${System.currentTimeMillis()} ${url.orEmpty()}"))
        url
    }

    private suspend fun listenBrainz(artist: String): List<String> {
        val mbid = mbid(artist) ?: return emptyList()
        val raw = http("https://labs.api.listenbrainz.org/similar-artists/json?artist_mbids=$mbid&algorithm=" +
            "session_based_days_7500_session_300_contribution_5_threshold_10_limit_100_filter_True_skip_30", emptyMap()) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
    }

    /** the artist's MusicBrainz id, kept for good ("-" when MusicBrainz has no clear match) */
    private suspend fun mbid(artist: String): String? {
        val key = "mb:" + Languages.keyOf(artist)
        store.get(key)?.let { return it.takeIf { v -> v != "-" } }
        val raw = mbGate.withLock {
            // MusicBrainz asks for at most one request a second
            val wait = 1_100 - (System.currentTimeMillis() - lastMb)
            if (wait > 0) delay(wait)
            lastMb = System.currentTimeMillis()
            http("https://musicbrainz.org/ws/2/artist/?query=" + URLEncoder.encode("artist:\"$artist\"", "UTF-8") + "&fmt=json&limit=3",
                mapOf("User-Agent" to "REPLAY/2.0 ( https://github.com/etcofficials/REPLAY )"))
        } ?: return null
        val arr = runCatching { JSONObject(raw).optJSONArray("artists") }.getOrNull()
        val best = (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optJSONObject(it) }
            .firstOrNull { it.optInt("score") >= 90 && Languages.keyOf(it.optString("name")) == Languages.keyOf(artist) }
        val id = best?.optString("id")?.takeIf { it.length == 36 }
        store.put(mapOf(key to (id ?: "-")))
        return id
    }

    private fun deezer(artist: String): List<String> {
        val found = http("https://api.deezer.com/search/artist?limit=3&q=" + URLEncoder.encode(artist, "UTF-8"), emptyMap()) ?: return emptyList()
        val arr = runCatching { JSONObject(found).optJSONArray("data") }.getOrNull() ?: return emptyList()
        val match = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.firstOrNull { Languages.keyOf(it.optString("name")) == Languages.keyOf(artist) } ?: return emptyList()
        val rel = http("https://api.deezer.com/artist/${match.optLong("id")}/related?limit=25", emptyMap()) ?: return emptyList()
        val r = runCatching { JSONObject(rel).optJSONArray("data") }.getOrNull() ?: return emptyList()
        return (0 until r.length()).mapNotNull { r.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
    }

    private fun cached(key: String): List<Pair<String, Double>>? = runCatching {
        val o = JSONObject(store.get(key) ?: return null)
        if (System.currentTimeMillis() - o.optLong("at") > 14 * 86_400_000L) return null
        val a = o.getJSONArray("v")
        (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getString(0) to p.getDouble(1) } }
    }.getOrNull()

    private fun save(key: String, v: List<Pair<String, Double>>) {
        store.put(mapOf(key to JSONObject().put("at", System.currentTimeMillis()).put("v", JSONArray(v.map { JSONArray().put(it.first).put(it.second) })).toString()))
    }

    companion object {
        fun get(url: String, headers: Map<String, String>): String? = runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", headers["User-Agent"] ?: "REPLAY/2.0 ( https://github.com/etcofficials/REPLAY )")
                headers.forEach { (k, v) -> if (k != "User-Agent") setRequestProperty(k, v) }
            }
            try { if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null } finally { conn.disconnect() }
        }.getOrNull()
    }
}

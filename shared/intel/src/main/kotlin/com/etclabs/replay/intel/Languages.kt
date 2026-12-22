// Languages.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** where each platform keeps the language answers (Android: SharedPreferences; Windows: a file) */
interface LanguageStore {
    fun all(): Map<String, String>
    fun put(artistKey: String, language: String)
}

/**
 * The language of each song, as exactly as REPLAY can know it, in this order:
 * 1. the title's own script (Gurmukhi is Punjabi, Devanagari Hindi) or a language written into it ([Lexicon]);
 * 2. JioSaavn's label for that very song (its public catalogue labels every song: "punjabi", "hindi", "english"…);
 * 3. the artist's language, when JioSaavn shows the artist singing in one language (an artist who sings in several,
 *    like Diljit Dosanjh in Punjabi and Hindi, is marked mixed, and each of their songs is looked up on its own).
 * Nothing else is assumed: a song with no answer is unknown. A Romanized-word [guess] exists for the few places that
 * need a hint, and is never treated as an answer.
 *
 * Answers are kept (artist entries under "a:", songs under "t:"), so each artist and song is asked about once.
 * Entries from REPLAY 2.0's first build (an artist's language read from one song) are only a last resort.
 */
class Languages(private val store: LanguageStore, private val fetch: (query: String) -> String? = ::jioSaavnSearch) {
    private val memory = ConcurrentHashMap<String, String>()
    @Volatile private var loaded = false

    private fun load() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            memory.putAll(store.all())
            loaded = true
        }
    }

    private fun remember(key: String, value: String) {
        memory[key] = value
        runCatching { store.put(key, value) }
    }

    /** the artist's one language; null when unknown, mixed or never looked up (never asks anyone) */
    fun known(artist: String): String? {
        load()
        if (isLabel(artist)) return null
        val k = keyOf(artist)
        val v2 = memory["a:$k"]
        return if (v2 != null) normalize(v2) else normalize(memory[k])
    }

    /** whether [artist] sings in several languages, so each of their songs needs its own answer */
    fun mixed(artist: String): Boolean {
        load()
        return isLabel(artist) || memory["a:" + keyOf(artist)] == Mixed
    }

    /** whether [artist] was ever looked up (even if the answer was "unknown") */
    fun looked(artist: String): Boolean {
        load()
        return isLabel(artist) || memory.containsKey("a:" + keyOf(artist))
    }

    /**
     * [track] with its real singer first when the catalogue only named a record label or channel ("T-Series", "Sony
     * Music India") and JioSaavn's label for the song named the singer; otherwise [track] as it is.
     */
    fun withRealArtist(track: Track): Track {
        val a = track.artists.firstOrNull().orEmpty()
        if (!isLabel(a)) return track
        load()
        val real = memory["r:" + trackKey(track.title, a)]?.takeIf { it.isNotBlank() } ?: return track
        return track.copy(artists = listOf(real) + track.artists)
    }

    /** records [language] for [track], learned from a trustworthy source (JioSaavn's own label for that song) */
    fun teach(track: Track, language: String) {
        load()
        val l = normalize(language) ?: return
        remember("t:" + trackKey(track.title, track.artists.firstOrNull().orEmpty()), l)
    }

    /** the language of this song as far as it's known now (never asks anyone) */
    fun of(track: Track): String? {
        load()
        // a song given its real singer still has its answer kept under the label it was first credited to
        if (track.artists.size > 1) track.artists.drop(1).forEach { a -> memory["t:" + trackKey(track.title, a)]?.let { v -> normalize(v)?.let { return it } } }
        return of(track.title, track.artists.firstOrNull().orEmpty())
    }

    fun of(title: String, artist: String): String? {
        load()
        Lexicon.script(title)?.let { return it }
        Lexicon.tagged(title)?.let { return it }
        memory["t:" + trackKey(title, artist)]?.let { v -> normalize(v)?.let { return it } }
        if (mixed(artist)) return null
        return known(artist)
    }

    /** [of], or failing that the title's Romanized words: a hint, never proof */
    fun guess(track: Track): String? = of(track) ?: Lexicon.guess(track.title)

    /**
     * Learns the languages of [tracks]: first each new artist (one search shows which languages they sing in and labels
     * several of their songs at once), then, one by one, songs by artists who sing in several languages. At most
     * [maxLookups] searches, [parallel] at a time, for at most [budgetMs]; late answers are still kept for next time.
     */
    suspend fun learn(tracks: List<Track>, budgetMs: Long = 4_000, maxLookups: Int = 40, parallel: Int = 4) {
        load()
        val gate = Semaphore(parallel)
        var left = maxLookups
        val artists = tracks.map { it.artists.firstOrNull().orEmpty() }.filter { it.isNotBlank() && !looked(it) }
            .distinctBy(::keyOf).take(left)
        left -= artists.size
        withTimeoutOrNull(budgetMs) {
            coroutineScope { artists.map { a -> async(IntelDispatchers.io) { gate.withPermit { lookUpArtist(a) } } }.awaitAll() }
            val songs = tracks.filter { t ->
                val a = t.artists.firstOrNull().orEmpty()
                a.isNotBlank() && Lexicon.script(t.title) == null && Lexicon.tagged(t.title) == null &&
                    !memory.containsKey("t:" + trackKey(t.title, a)) && (mixed(a) || known(a) == null)
            }.distinctBy { trackKey(it.title, it.artists.first()) }.take(left.coerceAtLeast(0))
            coroutineScope { songs.map { t -> async(IntelDispatchers.io) { gate.withPermit { lookUpSong(t.title, t.artists.first()) } } }.awaitAll() }
        }
    }

    /** REPLAY 2.0's first interface: the language of each song's main artist (looking new ones up) */
    suspend fun resolve(songs: List<Pair<String, String>>, budgetMs: Long = 2_500, maxLookups: Int = 12, parallel: Int = 4): Map<String, String?> {
        learn(songs.map { (t, a) -> Track("", t, listOf(a)) }, budgetMs, maxLookups, parallel)
        return songs.associate { (_, artist) -> keyOf(artist) to known(artist) }
    }

    private suspend fun lookUpArtist(artist: String) = withContext(IntelDispatchers.io) {
        val text = runCatching { fetch(artist) }.getOrNull() ?: return@withContext
        val songs = songsFrom(text).filter { (_, artists, _) -> artists.any { sameArtist(it, keyOf(artist)) } }
        // every one of the artist's songs in the answer gets its own label too
        songs.forEach { (title, _, lang) -> remember("t:" + trackKey(title, artist), lang) }
        val counts = songs.groupingBy { it.third }.eachCount()
        val total = counts.values.sum()
        val best = counts.maxByOrNull { it.value }
        val top = best?.key
        val n = best?.value ?: 0
        val value = when {
            top == null -> Unknown
            total >= 2 && n.toDouble() / total < 0.75 -> Mixed
            else -> top
        }
        remember("a:" + keyOf(artist), value)
    }

    private suspend fun lookUpSong(title: String, artist: String) = withContext(IntelDispatchers.io) {
        val want = Lexicon.base(title, listOf(artist))
        val label = isLabel(artist)
        // a song the catalogue only credits to a label is looked up by its title alone, and its singer is learned too
        val text = runCatching { fetch(if (label) want else "$want $artist") }.getOrNull() ?: return@withContext
        val songs = songsFrom(text)
        fun sameTitle(t: String): Boolean {
            val b = Lexicon.base(t)
            return b == want || (b.length >= 4 && want.length >= 4 && (b.startsWith(want) || want.startsWith(b)))
        }
        val hit = if (label) songs.firstOrNull { sameTitle(it.first) && want.length >= 4 }
        else songs.firstOrNull { (t, artists, _) -> sameTitle(t) && artists.any { sameArtist(it, keyOf(artist)) } }
        remember("t:" + trackKey(title, artist), hit?.third ?: Unknown)
        if (label && hit != null) hit.second.firstOrNull()?.let { remember("r:" + trackKey(title, artist), it) }
    }

    companion object {
        const val Unknown = "?"
        const val Mixed = "*"

        fun keyOf(artist: String): String = artist.trim().lowercase()

        private val labelWords = Regex("\\b(music|records|recordz|series|official|entertainment|films?|studios?|vevo|productions?|media|label|tv|channel|originals|company|hits|songs)\\b")

        /** whether [artist] is a record label or channel rather than a singer ("T-Series", "Zee Music Company") */
        fun isLabel(artist: String): Boolean {
            val k = keyOf(artist)
            return k.isNotEmpty() && (labelWords.containsMatchIn(k) || k == "t-series" || k == "yrf" || k == "saregama" || k == "tips official")
        }

        /** a song's key for the language store: its plain title and main artist */
        fun trackKey(title: String, artist: String): String = Lexicon.base(title, listOf(artist)).take(48) + "|" + keyOf(artist)

        private fun sameArtist(a: String, b: String) = a == b || (a.length >= 4 && b.length >= 4 && (a.contains(b) || b.contains(a)))

        /** the label to compare, or null when unknown ("unknown", "instrumental", mixed and blanks count as unknown) */
        fun normalize(raw: String?): String? =
            raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "unknown" && it != "instrumental" && it != Unknown && it != Mixed }

        /** how a language is shown in a mix's name: "punjabi" → "Punjabi" */
        fun display(language: String): String = language.replaceFirstChar { it.uppercase() }

        /**
         * The language most of [languages] (the person's own picks, oldest first) are in, newer picks weighing more,
         * when it's clearly one (60% of the known weight); null when mixed or unknown.
         */
        fun sessionLanguage(languages: List<String?>): String? {
            val weights = HashMap<String, Double>()
            var total = 0.0
            languages.forEachIndexed { i, raw ->
                val lang = normalize(raw) ?: return@forEachIndexed
                val w = 1.0 + i.toDouble() / languages.size * 2.0
                weights[lang] = (weights[lang] ?: 0.0) + w
                total += w
            }
            if (total == 0.0) return null
            val (top, w) = weights.maxByOrNull { it.value } ?: return null
            return top.takeIf { w / total >= 0.6 }
        }

        /** whether a song in [candidate] may follow a session in [session]: only two known, different languages clash */
        fun fits(candidate: String?, session: String?): Boolean {
            val c = normalize(candidate) ?: return true
            val s = normalize(session) ?: return true
            return c == s
        }

        /** each song in a JioSaavn search answer: its title, its primary artists and its language */
        fun songsFrom(json: String): List<Triple<String, List<String>, String>> {
            val results = runCatching { JSONObject(json).optJSONArray("results") }.getOrNull() ?: return emptyList()
            return (0 until results.length()).mapNotNull { i ->
                val r = results.optJSONObject(i) ?: return@mapNotNull null
                val lang = normalize(r.optString("language")) ?: return@mapNotNull null
                val primary = r.optJSONObject("more_info")?.optJSONObject("artistMap")?.optJSONArray("primary_artists")
                val names = (0 until (primary?.length() ?: 0)).mapNotNull { primary?.optJSONObject(it)?.optString("name")?.let(::keyOf) }
                val title = r.optString("title").ifBlank { r.optString("song") }.replace("&quot;", "\"").replace("&amp;", "&")
                Triple(title, names, lang)
            }
        }

        /** the language in a JioSaavn search answer for a result by [artist] (REPLAY 2.0's first build) */
        fun languageFrom(json: String, artist: String): String? {
            val songs = songsFrom(json)
            val want = keyOf(artist)
            return songs.firstOrNull { (_, names, _) -> names.any { sameArtist(it, want) } }?.third
                ?: songs.firstOrNull { it.second.isEmpty() }?.third
        }

        /** JioSaavn's public search for [query] (ten songs); null when it fails */
        fun jioSaavnSearch(query: String): String? {
            val url = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=android&p=1&n=10&q=" +
                URLEncoder.encode(query, "UTF-8").replace("+", "%20")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_000
                readTimeout = 5_000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            return try {
                if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }
}

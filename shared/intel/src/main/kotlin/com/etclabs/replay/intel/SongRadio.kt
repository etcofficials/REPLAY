// SongRadio.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

/**
 * What plays after one song picked on its own (from Home, Search, an album, a playlist, a mix…): a radio grown from
 * that song, never the next card on the screen it was picked from. The same on Android and Windows.
 *
 * 1. The song's language is worked out (its own JioSaavn label, its script, or its artist's one language).
 * 2. The catalogue's radio for the song gives the candidates; songs in another known language are dropped, and so are
 *    songs whose language is unknown unless their title clearly reads as the same language. If too few are left, the
 *    radios of the best of them are added (a second step out, still in the language).
 * 3. The person's own songs that go with it (same language, by artists in the radio) are mixed in now and then.
 * 4. The order keeps the catalogue's (it's what sounds alike), lifts artists the person already loves into the first
 *    few songs, so the radio opens close to home and reaches further later, never plays one artist twice in a row and
 *    plays the picked song's own artist at most three times in the first fifteen.
 */
class SongRadio(private val catalogue: Catalogue, private val languages: Languages) {

    /**
     * The songs to follow [seed], at most [size]: [first] is the catalogue's radio when the app already has it (so it
     * isn't asked twice); [taste] is the person's profile when it's ready (the radio works without it).
     */
    suspend fun build(seed: Track, taste: Taste?, first: List<Track>? = null, size: Int = 50, budgetMs: Long = 6_000): List<Track> {
        val raw = (first ?: runCatching { catalogue.radio(seed) }.getOrDefault(emptyList())).filter { it.id != seed.id }
        languages.learn(listOf(seed) + raw, budgetMs = budgetMs, maxLookups = 50, parallel = 6)
        val pool = raw.map(languages::withRealArtist)
        val lang = languages.of(seed) ?: taste?.languageOf(seed)
        val seen = hashSetOf(seed.id, MixEngine.songKey(seed))
        fun fits(t: Track): Boolean {
            if (!MixEngine.playable(t) || taste?.allows(t) == false) return false
            if (lang == null) return true
            val l = languages.of(t) ?: taste?.languageOf(t)
            return if (l != null) l == lang else (t.artistKey == seed.artistKey || Lexicon.guess(t.title) == lang)
        }
        val picked = pool.filter { fits(it) && seen.add(it.id) && seen.add(MixEngine.songKey(it)) }.toMutableList()
        if (picked.size < 30) {
            val more = picked.take(3).ifEmpty { pool.take(2) }.flatMap { s -> runCatching { catalogue.radio(s) }.getOrDefault(emptyList()) }
                .also { languages.learn(it, budgetMs = budgetMs, maxLookups = 40, parallel = 6) }.map(languages::withRealArtist)
            picked += more.filter { fits(it) && seen.add(it.id) && seen.add(MixEngine.songKey(it)) }
        }
        // the person's own songs that go with this one: same language, by an artist the radio brought up
        val radioArtists = picked.map { it.artistKey }.toSet()
        val own = taste?.favourites(lang, 200).orEmpty()
            .filter { it.id != seed.id && it.artistKey in radioArtists && seen.add(it.id) && seen.add(MixEngine.songKey(it)) }
            .take(size / 6)
        return order(seed, picked, own, taste, size)
    }

    private fun order(seed: Track, radio: List<Track>, own: List<Track>, taste: Taste?, size: Int): List<Track> {
        // close to home first: within the radio's first twenty, artists the person loves move up into the opening songs
        val head = radio.take(20)
        val opening = head.sortedByDescending { if ((taste?.affinity(it) ?: 0.0) > 0.5) 1 else 0 }.take(6)
        val rest = (head - opening.toSet()) + radio.drop(20)
        val merged = ArrayList<Track>(opening)
        val ownLeft = ArrayDeque(own)
        rest.forEachIndexed { i, t ->
            merged += t
            if (i % 5 == 3 && ownLeft.isNotEmpty()) merged += ownLeft.removeFirst()
        }
        merged += ownLeft
        // spread artists: never twice in a row, the seed's artist at most three times in the first fifteen
        val out = ArrayList<Track>()
        val waiting = ArrayDeque(merged)
        var guard = 0
        while (waiting.isNotEmpty() && out.size < size && guard++ < merged.size * 4) {
            val t = waiting.removeFirst()
            val sameAsLast = out.lastOrNull()?.artistKey == t.artistKey
            val seedHeavy = t.artistKey == seed.artistKey && out.size < 15 && out.count { it.artistKey == seed.artistKey } >= 3
            if ((sameAsLast || seedHeavy) && waiting.any { it.artistKey != t.artistKey }) waiting.addLast(t) else out += t
        }
        return out
    }
}

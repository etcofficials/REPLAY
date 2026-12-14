// SuggestionBlend.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

/**
 * Suggested for You from two pools: [personal] (songs near what this person plays, likes or keeps) and [discovery]
 * (real catalogue picks that need no history). Taken three personal to two discovery while both last, then whatever is
 * left, so familiar-adjacent songs never crowd out new ones and someone new still gets a full row from discovery
 * alone. Each song once, at most [perArtist] songs by one artist, at most [size] in all. Pure, so it's tested directly.
 */
fun <T> blendSuggestions(
    personal: List<T>,
    discovery: List<T>,
    idOf: (T) -> String,
    artistOf: (T) -> String,
    size: Int = 24,
    perArtist: Int = 2,
): List<T> {
    val out = ArrayList<T>(size)
    val seen = HashSet<String>()
    val perArtistCount = HashMap<String, Int>()
    fun take(item: T): Boolean {
        val id = idOf(item)
        if (!seen.add(id)) return false
        val artist = artistOf(item).trim().lowercase()
        if (artist.isNotEmpty()) {
            val n = perArtistCount[artist] ?: 0
            if (n >= perArtist) return false
            perArtistCount[artist] = n + 1
        }
        out += item
        return true
    }
    val p = personal.iterator()
    val d = discovery.iterator()
    while (out.size < size && (p.hasNext() || d.hasNext())) {
        var personalTaken = 0
        while (personalTaken < 3 && p.hasNext() && out.size < size) if (take(p.next())) personalTaken++
        var discoveryTaken = 0
        while (discoveryTaken < 2 && d.hasNext() && out.size < size) if (take(d.next())) discoveryTaken++
    }
    return out
}

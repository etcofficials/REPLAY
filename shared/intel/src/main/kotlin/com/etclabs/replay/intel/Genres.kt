// Genres.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

/**
 * The kinds of music a genre mix can be about. The catalogue has no genre labels, so a genre is recognised the way
 * listeners name it: by the words in titles and artist names ("MONTAGEM", "phonk", "slowed + reverb", "shabad"), and
 * then by artist (someone with two or more such songs counts as that genre's artist). [query] is what the catalogue's
 * own playlists for the genre are found with.
 */
enum class Genre(val label: String, val words: List<String>, val query: String) {
    Funk("Funk", listOf("funk", "phonk", "montagem", "automotivo", "mtg", "baile", "brazilian", "tropa"), "brazilian funk phonk"),
    LoFi("Lo-fi", listOf("lofi", "lo-fi", "lo fi", "slowed", "reverb", "chillhop"), "lofi slowed reverb"),
    HipHop("Hip-Hop", listOf("rap", "hip hop", "hip-hop", "drill", "cypher", "freestyle", "trap"), "hip hop rap"),
    Devotional("Devotional", listOf("bhajan", "aarti", "shabad", "gurbani", "kirtan", "mantra", "chalisa", "bhakti", "waheguru", "naat", "devotional"), "devotional"),
    Sufi("Sufi", listOf("sufi", "qawwali", "ghazal"), "sufi qawwali"),
    Bhangra("Bhangra", listOf("bhangra", "dhol", "boliyan", "giddha"), "bhangra"),
    ;

    private val pattern = Regex("\\b(" + words.joinToString("|") { Regex.escape(it) } + ")\\b")

    fun matches(text: String): Boolean = pattern.containsMatchIn(text.lowercase())

    fun matches(track: Track): Boolean = matches(track.title) || track.artists.any { matches(it) }

    companion object {
        /** the genres [track]'s own words place it in */
        fun of(track: Track): List<Genre> = entries.filter { it.matches(track) }
    }
}

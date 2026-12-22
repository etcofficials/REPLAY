// Taste.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

import kotlin.math.exp
import kotlin.math.ln

/** a song as both apps know it: the catalogue's id, title and artists (main artist first) */
data class Track(val id: String, val title: String, val artists: List<String>, val durationSec: Int = 0, val artwork: String? = null) {
    val artistKey: String get() = Languages.keyOf(artists.firstOrNull().orEmpty())
    val artistKeys: List<String> get() = artists.map(Languages::keyOf).filter { it.isNotEmpty() }
}

/** one play from the synced listening history: what, when, and for how long it was heard */
data class Listen(val track: Track, val at: Long, val playedMs: Long)

/**
 * What a person's listening says about them, worked out from data both apps share through REPLAY Cloud (the listening
 * history with how long each song was heard, likes, and the songs and artists they asked not to hear). Nothing is
 * guessed: an artist with no known language simply has none, and a new listener's profile says so ([isNew]).
 *
 * - Recent listening counts most: a play's weight halves every [HalfLifeDays] days, so a change of habit (more
 *   Punjabi this week) shows within days, while years of history still count a little.
 * - A song heard to at least 60% (or past 90 s) is a real listen; one dropped in its first 30 s is a skip, and an
 *   artist skipped again and again is kept out of mixes.
 */
class Taste private constructor(
    /** each artist's affinity (recent full listens and likes raise it, skips lower it) */
    val artistScore: Map<String, Double>,
    /** the share of recent listening in each known language, adding up to 1 */
    val languageShare: Map<String, Double>,
    /** how often each song was really listened to, and when last */
    val plays: Map<String, Int>,
    val lastPlayed: Map<String, Long>,
    val liked: Set<String>,
    val disliked: Set<String>,
    val avoidedArtists: Set<String>,
    /** every song this person has listened to or liked, by id */
    val known: Map<String, Track>,
    /** each known artist's language, as far as it's known */
    val artistLanguage: Map<String, String>,
    val listens: Int,
    val now: Long,
    /** each known song's own language, as far as it's known */
    val trackLanguage: Map<String, String> = emptyMap(),
    /** the share of recent listening in each genre ([Genre]); a song can be in none */
    val genreShare: Map<Genre, Double> = emptyMap(),
    /** artists who make each genre for this person (two or more of their songs carry the genre's words) */
    val genreArtists: Map<Genre, Set<String>> = emptyMap(),
) {
    /** too little listening to know much yet: mixes start broad and say so */
    val isNew: Boolean get() = listens < ColdStartListens

    /** the languages this person really listens to (at least [min] of recent listening), most first */
    fun topLanguages(min: Double = 0.08): List<String> = languageShare.entries.filter { it.value >= min }.sortedByDescending { it.value }.map { it.key }

    fun languageOf(track: Track): String? = trackLanguage[track.id] ?: artistLanguage[track.artistKey]

    /** the genres this person really listens to (at least [min] of recent listening), most first */
    fun topGenres(min: Double = 0.08): List<Genre> = genreShare.entries
        .filter { (g, share) -> share >= min && known.values.count { inGenre(it, g) } >= 8 }
        .sortedByDescending { it.value }.map { it.key }

    /** whether [track] is in [genre]: its own words say so, or it's by one of this person's artists for that genre */
    fun inGenre(track: Track, genre: Genre): Boolean = genre.matches(track) || track.artistKey in genreArtists[genre].orEmpty()

    /** how much this person likes [track]'s artists (0 for strangers, negative for skipped ones) */
    fun affinity(track: Track): Double = track.artistKeys.filterNot(Languages::isLabel).maxOfOrNull { artistScore[it] ?: 0.0 } ?: 0.0

    /** this person's favourite songs, optionally only in [language], best first: plays weighted by how recent they are */
    fun favourites(language: String? = null, limit: Int = 60): List<Track> =
        known.values.asSequence()
            .filter { it.id !in disliked && it.artistKey !in avoidedArtists }
            .filter { language == null || languageOf(it) == language }
            .sortedByDescending { favouriteScore(it) }
            .take(limit).toList()

    fun favouriteScore(track: Track): Double {
        val p = plays[track.id] ?: 0
        val ageDays = ((now - (lastPlayed[track.id] ?: 0L)) / DayMs).coerceAtLeast(0L).toDouble()
        val recency = exp(-ageDays / 45.0)
        return ln(1.0 + p) * (0.5 + recency) + (if (track.id in liked) 1.2 else 0.0)
    }

    /** whether [track] may be recommended at all: not disliked, not by an artist this person keeps skipping */
    fun allows(track: Track): Boolean = track.id !in disliked && track.artistKey !in avoidedArtists && track.title.isNotBlank() && track.artists.isNotEmpty()

    companion object {
        const val HalfLifeDays = 21.0
        const val ColdStartListens = 20
        const val DayMs = 86_400_000L

        /**
         * The profile from [history] (any order), [liked] songs, [dislikedIds] and [dislikedArtists], with each
         * artist's language from [languageOf] (null when unknown).
         */
        fun build(
            history: List<Listen>,
            liked: List<Track>,
            dislikedIds: Set<String> = emptySet(),
            dislikedArtists: Set<String> = emptySet(),
            /** each song's language (null when unknown) */
            languageOf: (Track) -> String?,
            now: Long = System.currentTimeMillis(),
            /** languages the person chose (the app's content language), used only while their listening shows none */
            hints: List<String> = emptyList(),
        ): Taste {
            val artist = HashMap<String, Double>()
            val skips = HashMap<String, Int>()
            val fulls = HashMap<String, Int>()
            val lang = HashMap<String, Double>()
            val plays = HashMap<String, Int>()
            val last = HashMap<String, Long>()
            val known = LinkedHashMap<String, Track>()
            val artistLang = HashMap<String, String>()
            var listens = 0
            val trackLang = HashMap<String, String>()
            val genreWeight = HashMap<Genre, Double>()
            val genreHits = HashMap<Genre, HashMap<String, Int>>()
            var weightTotal = 0.0
            for (l in history) {
                val t = l.track
                if (t.id.isBlank()) continue
                known.putIfAbsent(t.id, t)
                val ageDays = ((now - l.at) / DayMs).coerceAtLeast(0L).toDouble()
                val w = Math.pow(0.5, ageDays / HalfLifeDays)
                val dur = t.durationSec * 1000L
                val full = l.playedMs >= 90_000 || (dur > 0 && l.playedMs >= dur * 0.6)
                val skip = l.playedMs < 30_000 && (dur <= 0 || l.playedMs < dur * 0.25)
                val key = t.artistKey
                if (full) {
                    listens++
                    plays[t.id] = (plays[t.id] ?: 0) + 1
                    last[t.id] = maxOf(last[t.id] ?: 0L, l.at)
                    t.artistKeys.forEachIndexed { i, a -> artist[a] = (artist[a] ?: 0.0) + w * (if (i == 0) 1.0 else 0.5) }
                    fulls[key] = (fulls[key] ?: 0) + 1
                    languageOf(t)?.let { lg -> trackLang[t.id] = lg; artistLang.putIfAbsent(key, lg); lang[lg] = (lang[lg] ?: 0.0) + w }
                    weightTotal += w
                    Genre.of(t).forEach { g ->
                        genreWeight[g] = (genreWeight[g] ?: 0.0) + w
                        val hits = genreHits.getOrPut(g) { HashMap() }
                        hits[key] = (hits[key] ?: 0) + 1
                    }
                } else if (skip) {
                    artist[key] = (artist[key] ?: 0.0) - 0.4 * w
                    skips[key] = (skips[key] ?: 0) + 1
                }
            }
            for (t in liked) {
                known.putIfAbsent(t.id, t)
                t.artistKeys.forEach { a -> artist[a] = (artist[a] ?: 0.0) + 1.5 }
                languageOf(t)?.let { lg -> trackLang[t.id] = lg; artistLang.putIfAbsent(t.artistKey, lg); lang[lg] = (lang[lg] ?: 0.0) + 0.6 }
            }
            known.values.forEach { t -> if (t.id !in trackLang) languageOf(t)?.let { trackLang[t.id] = it; artistLang.putIfAbsent(t.artistKey, it) } }
            // a genre's artists: two or more of their songs carry its words; their other songs then count for it too
            val gArtists = genreHits.mapValues { (_, hits) -> hits.filter { it.value >= 2 }.keys }
            if (weightTotal > 0) {
                for (l in history) {
                    val t = l.track
                    val ageDays = ((now - l.at) / DayMs).coerceAtLeast(0L).toDouble()
                    val w = Math.pow(0.5, ageDays / HalfLifeDays)
                    gArtists.forEach { (g, artists) -> if (t.artistKey in artists && !g.matches(t)) genreWeight[g] = (genreWeight[g] ?: 0.0) + w * 0.5 }
                }
            }
            val genreShare = if (weightTotal > 0) genreWeight.mapValues { (it.value / weightTotal).coerceAtMost(1.0) } else emptyMap()
            // skipped at least four times and almost never heard through: kept out of recommendations
            val avoided = skips.filter { (a, n) -> n >= 4 && (fulls[a] ?: 0) * 3 < n }.keys + dislikedArtists.map(Languages::keyOf)
            val total = lang.values.sum()
            val hinted = hints.mapNotNull { Languages.normalize(it) }.distinct()
            val share = when {
                total > 0 -> lang.mapValues { it.value / total }
                hinted.isNotEmpty() -> hinted.associateWith { 1.0 / hinted.size }
                else -> emptyMap()
            }
            return Taste(artist, share, plays, last, liked.map { it.id }.toSet(), dislikedIds, avoided.toSet(), known, artistLang, listens, now, trackLang, genreShare, gArtists)
        }
    }
}

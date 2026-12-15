// RecapStats.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.recap

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/** one recorded listen as the library holds it: which song, when (the phone's local date and time), and how long it was heard */
data class RecapEvent(val songId: String, val at: LocalDateTime, val playMs: Long)

data class RecapSong(val songId: String, val title: String, val artists: List<String>)

data class RankedSong(val songId: String, val title: String, val artist: String, val plays: Int, val minutes: Int)
data class RankedArtist(val name: String, val plays: Int, val minutes: Int)

/** What a recap can truthfully say. A metric that can't be known is null or empty and the screen leaves it out. */
data class Recap(
    val month: YearMonth,
    /** the month is over: these numbers are final */
    val isFinal: Boolean,
    val totalMinutes: Int,
    val tracksPlayed: Int,
    val distinctSongs: Int,
    val distinctArtists: Int,
    val topSongs: List<RankedSong>,
    val topArtists: List<RankedArtist>,
    val mostActiveDay: LocalDate?,
    val mostActiveDayMinutes: Int,
    /** minutes listened on each day of the month, index 0 = the 1st */
    val dailyMinutes: List<Int>,
    /** the song played the most times on one single day (null when nothing was repeated) */
    val mostRepeated: RankedSong?,
    val mostRepeatedCount: Int,
    /** artists whose first ever listen in the library was this month */
    val artistsDiscovered: Int?,
)

enum class RecapEligibility { Eligible, TooFewListens, TooFewSongs, TooFewArtists, TooFewDays, TooLittleTime }

/**
 * REPLAY's December recap, worked out only from this phone's real listening history.
 *
 * What counts as a listen (everything else is left out, never guessed at):
 * - heard for at least 30 seconds (the same bar the history itself uses), and not more than 6 hours in one go;
 * - dated inside the month and not in the future;
 * - the same song recorded twice at the same instant counts once (duplicate records).
 *
 * Who gets a recap (all must hold, over valid listens in the month): at least 25 listens, 10 different songs,
 * 5 different artists, listening on 3 different days, and 30 minutes in all. Below that a recap would be a handful
 * of repeats dressed up as a summary, so none is shown.
 *
 * While the month is still going the recap is "so far" and keeps updating; it's marked final only after the last day.
 * Genres aren't included: the library holds no reliable genre for a song.
 */
object RecapCalculator {
    const val MinListenMs = 30_000L
    const val MaxListenMs = 6L * 3_600_000L
    const val MinListens = 25
    const val MinSongs = 10
    const val MinArtists = 5
    const val MinDays = 3
    const val MinMinutes = 30

    fun validListens(events: List<RecapEvent>, month: YearMonth, now: LocalDateTime): List<RecapEvent> =
        events.asSequence()
            .filter { it.playMs in MinListenMs..MaxListenMs }
            .filter { YearMonth.from(it.at) == month && !it.at.isAfter(now) }
            .distinctBy { it.songId to it.at }
            .toList()

    fun eligibility(valid: List<RecapEvent>, songs: Map<String, RecapSong>): RecapEligibility {
        if (valid.size < MinListens) return RecapEligibility.TooFewListens
        if (valid.map { it.songId }.toSet().size < MinSongs) return RecapEligibility.TooFewSongs
        val artists = valid.flatMap { songs[it.songId]?.artists.orEmpty() }.toSet()
        if (artists.size < MinArtists) return RecapEligibility.TooFewArtists
        if (valid.map { it.at.toLocalDate() }.toSet().size < MinDays) return RecapEligibility.TooFewDays
        if (valid.sumOf { it.playMs } / 60_000L < MinMinutes) return RecapEligibility.TooLittleTime
        return RecapEligibility.Eligible
    }

    /**
     * The recap, or null when the person isn't eligible.
     * [firstListenOfArtist] is each artist's first ever listen in the whole library (for "artists discovered"); when it
     * isn't known the metric is left out.
     */
    fun compute(
        events: List<RecapEvent>,
        songs: Map<String, RecapSong>,
        month: YearMonth,
        now: LocalDateTime,
        firstListenOfArtist: Map<String, LocalDateTime>? = null,
    ): Pair<RecapEligibility, Recap?> {
        val valid = validListens(events, month, now)
        val eligibility = eligibility(valid, songs)
        if (eligibility != RecapEligibility.Eligible) return eligibility to null

        fun minutes(ms: Long) = (ms / 60_000L).toInt()
        val bySong = valid.groupBy { it.songId }
        val topSongs = bySong.map { (id, list) ->
            val s = songs[id]
            RankedSong(id, s?.title.orEmpty(), s?.artists?.firstOrNull().orEmpty(), list.size, minutes(list.sumOf { it.playMs }))
        }.filter { it.title.isNotBlank() }
            .sortedWith(compareByDescending<RankedSong> { it.plays }.thenByDescending { it.minutes }.thenBy { it.title }).take(5)

        val byArtist = HashMap<String, MutableList<RecapEvent>>()
        valid.forEach { e -> songs[e.songId]?.artists?.distinct()?.forEach { a -> byArtist.getOrPut(a) { ArrayList() }.add(e) } }
        val topArtists = byArtist.map { (name, list) -> RankedArtist(name, list.size, minutes(list.sumOf { it.playMs })) }
            .sortedWith(compareByDescending<RankedArtist> { it.plays }.thenByDescending { it.minutes }.thenBy { it.name }).take(5)

        val days = month.lengthOfMonth()
        val daily = IntArray(days)
        val msPerDay = LongArray(days)
        valid.forEach { msPerDay[it.at.dayOfMonth - 1] += it.playMs }
        for (i in 0 until days) daily[i] = minutes(msPerDay[i])
        val activeIndex = msPerDay.indices.maxByOrNull { msPerDay[it] } ?: 0

        // the song played the most times in a single day
        var repeated: RankedSong? = null
        var repeatedCount = 0
        valid.groupBy { it.songId to it.at.toLocalDate() }.forEach { (key, list) ->
            if (list.size > repeatedCount && list.size >= 2) {
                val s = songs[key.first]
                if (s != null) {
                    repeatedCount = list.size
                    repeated = RankedSong(key.first, s.title, s.artists.firstOrNull().orEmpty(), list.size, minutes(list.sumOf { it.playMs }))
                }
            }
        }

        val discovered = firstListenOfArtist?.let { first ->
            byArtist.keys.count { a -> first[a]?.let { YearMonth.from(it) == month } == true }
        }

        return eligibility to Recap(
            month = month,
            isFinal = now.toLocalDate().isAfter(month.atEndOfMonth()),
            totalMinutes = minutes(valid.sumOf { it.playMs }),
            tracksPlayed = valid.size,
            distinctSongs = bySong.size,
            distinctArtists = byArtist.size,
            topSongs = topSongs,
            topArtists = topArtists,
            mostActiveDay = month.atDay(activeIndex + 1),
            mostActiveDayMinutes = daily[activeIndex],
            dailyMinutes = daily.toList(),
            mostRepeated = repeated,
            mostRepeatedCount = repeatedCount,
            artistsDiscovered = discovered,
        )
    }

    /** the month the recap is about: this December while it's December 2026 or later in the year it belongs to */
    fun recapMonth(now: LocalDateTime): YearMonth? = if (now.year == 2026 && now.monthValue == 12) YearMonth.of(2026, 12)
    else if (now.isAfter(LocalDateTime.of(2026, 12, 31, 23, 59, 59))) YearMonth.of(2026, 12) else null
}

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

/** the one line REPLAY may say about how someone listened; each is chosen by a stated rule on real numbers (see [RecapCalculator.personalityOf]) */
enum class Personality { Marathoner, Loyalist, Repeater, NightOwl, EarlyBird, Explorer, Balanced }

/** [value] is the number that decided it (a percentage, or minutes for the marathoner), shown next to the description */
data class PersonalityResult(val kind: Personality, val value: Int)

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
    /** listening sessions: listens less than 30 minutes apart belong to one session */
    val sessions: Int = 0,
    val avgSessionMinutes: Int = 0,
    /** minutes listened in each hour of the day, index 0 = midnight to 1 am */
    val hourMinutes: List<Int> = emptyList(),
    /** the number one song's plays on each day of the month */
    val numberOneDaily: List<Int> = emptyList(),
    /** the song heard on the most different days (and how many), at least two */
    val mostReturned: RankedSong? = null,
    val mostReturnedDays: Int = 0,
    /** artists first heard this month, the most played first (only when the first-listen history is known) */
    val discoveredArtists: List<String> = emptyList(),
    val personality: PersonalityResult? = null,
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
    const val SessionGapMinutes = 30L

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

        val discoveredNames = firstListenOfArtist?.let { first ->
            byArtist.filterKeys { a -> first[a]?.let { YearMonth.from(it) == month } == true }
                .entries.sortedByDescending { it.value.size }.map { it.key }
        }
        val discovered = discoveredNames?.size

        // sessions: a listen that starts within 30 minutes of the previous one ending belongs to the same session
        val ordered = valid.sortedBy { it.at }
        var sessions = 0
        var previousEnd: LocalDateTime? = null
        ordered.forEach { e ->
            val end = previousEnd
            if (end == null || java.time.Duration.between(end, e.at).toMinutes() > SessionGapMinutes) sessions++
            previousEnd = e.at.plusNanos(e.playMs * 1_000_000L)
        }
        val totalMinutes = minutes(valid.sumOf { it.playMs })
        val hourMs = LongArray(24)
        valid.forEach { hourMs[it.at.hour] += it.playMs }
        val hours = hourMs.map { minutes(it) }

        val numberOne = topSongs.firstOrNull()
        val numberOneDaily = numberOne?.let { s ->
            IntArray(days).also { arr -> valid.filter { it.songId == s.songId }.forEach { arr[it.at.dayOfMonth - 1]++ } }.toList()
        }.orEmpty()

        var returned: RankedSong? = null
        var returnedDays = 0
        bySong.forEach { (id, list) ->
            val distinctDays = list.map { it.at.toLocalDate() }.toSet().size
            val s = songs[id]
            if (s != null && distinctDays >= 2 && (distinctDays > returnedDays || (distinctDays == returnedDays && list.size > (returned?.plays ?: 0)))) {
                returnedDays = distinctDays
                returned = RankedSong(id, s.title, s.artists.firstOrNull().orEmpty(), list.size, minutes(list.sumOf { it.playMs }))
            }
        }

        val avgSession = if (sessions > 0) totalMinutes / sessions else 0
        val personality = personalityOf(
            totalMinutes = totalMinutes, tracks = valid.size, distinctArtists = byArtist.size, avgSessionMinutes = avgSession,
            topArtistPlays = topArtists.firstOrNull()?.plays ?: 0, topSongPlays = numberOne?.plays ?: 0, hourMinutes = hours,
        )

        return eligibility to Recap(
            month = month,
            isFinal = now.toLocalDate().isAfter(month.atEndOfMonth()),
            totalMinutes = totalMinutes,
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
            sessions = sessions,
            avgSessionMinutes = avgSession,
            hourMinutes = hours,
            numberOneDaily = numberOneDaily,
            mostReturned = returned,
            mostReturnedDays = returnedDays,
            discoveredArtists = discoveredNames.orEmpty().take(5),
            personality = personality,
        )
    }

    /**
     * One honest line about how someone listened, from the first rule that holds (nothing is guessed):
     * Marathoner: sessions average 45 minutes or more; Loyalist: one artist is 35% of the listens; Repeater: one song is
     * 12% of the listens; Night owl: 40% of the time falls between 10 pm and 4 am; Early bird: 35% between 5 and 9 am;
     * Explorer: at least half as many different artists as listens; otherwise Balanced.
     */
    fun personalityOf(
        totalMinutes: Int, tracks: Int, distinctArtists: Int, avgSessionMinutes: Int,
        topArtistPlays: Int, topSongPlays: Int, hourMinutes: List<Int>,
    ): PersonalityResult {
        if (tracks <= 0) return PersonalityResult(Personality.Balanced, 0)
        fun pct(part: Int, whole: Int) = if (whole <= 0) 0 else part * 100 / whole
        val night = (22..23).sumOf { hourMinutes.getOrElse(it) { 0 } } + (0..3).sumOf { hourMinutes.getOrElse(it) { 0 } }
        val early = (5..8).sumOf { hourMinutes.getOrElse(it) { 0 } }
        return when {
            avgSessionMinutes >= 45 -> PersonalityResult(Personality.Marathoner, avgSessionMinutes)
            pct(topArtistPlays, tracks) >= 35 -> PersonalityResult(Personality.Loyalist, pct(topArtistPlays, tracks))
            pct(topSongPlays, tracks) >= 12 -> PersonalityResult(Personality.Repeater, pct(topSongPlays, tracks))
            pct(night, totalMinutes) >= 40 -> PersonalityResult(Personality.NightOwl, pct(night, totalMinutes))
            pct(early, totalMinutes) >= 35 -> PersonalityResult(Personality.EarlyBird, pct(early, totalMinutes))
            pct(distinctArtists, tracks) >= 50 -> PersonalityResult(Personality.Explorer, pct(distinctArtists, tracks))
            else -> PersonalityResult(Personality.Balanced, 0)
        }
    }

    /** the month the recap is about: this December while it's December 2026 or later in the year it belongs to */
    fun recapMonth(now: LocalDateTime): YearMonth? = if (now.year == 2026 && now.monthValue == 12) YearMonth.of(2026, 12)
    else if (now.isAfter(LocalDateTime.of(2026, 12, 31, 23, 59, 59))) YearMonth.of(2026, 12) else null
}

// Recap.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

data class RecapSong(val song: Song, val plays: Int, val minutes: Int)
data class RecapArtist(val name: String, val plays: Int, val minutes: Int)

data class DesktopRecap(
    val month: YearMonth,
    val isFinal: Boolean,
    val totalMinutes: Int,
    val plays: Int,
    val songs: Int,
    val artists: Int,
    val topSongs: List<RecapSong>,
    val topArtists: List<RecapArtist>,
    val busiestDay: LocalDate?,
    val busiestMinutes: Int,
    val daily: List<Int>,
    val personality: Pair<String, String>,
)

/**
 * The December 2026 recap on Windows, from the listening history this account syncs (Android and Windows plays alike),
 * with Android's rules: a listen counts from 30 s up to 6 hours, inside the month and not in the future, a duplicate
 * counted once; a recap needs 25 listens, 10 songs, 5 artists, 3 days and 30 minutes. The personality line uses the same
 * stated rules on the same numbers. While December runs it's "so far"; it's final after the 31st.
 * This PC reads the newest 800 plays of the history, so a very heavy month can be undercounted here; it never overcounts.
 */
object Recap {
    fun compute(history: List<Play>, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): DesktopRecap? {
        val month = if (now.year == 2026 && now.monthValue == 12 || now.isAfter(LocalDateTime.of(2026, 12, 31, 23, 59, 59))) YearMonth.of(2026, 12) else return null
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        fun dt(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
        val valid = history.asSequence()
            .filter { it.playMs in 30_000L..6L * 3_600_000L && it.playedAt in 1..nowMs && YearMonth.from(dt(it.playedAt)) == month }
            .distinctBy { it.song.id to it.playedAt }.toList()
        val artistsOf = { p: Play -> p.song.artists.map { it.second }.filter { it.isNotBlank() }.distinct() }
        val songCount = valid.map { it.song.id }.toSet().size
        val artistSet = valid.flatMap(artistsOf).toSet()
        val days = valid.map { dt(it.playedAt).toLocalDate() }.toSet()
        val totalMin = (valid.sumOf { it.playMs } / 60_000L).toInt()
        if (valid.size < 25 || songCount < 10 || artistSet.size < 5 || days.size < 3 || totalMin < 30) return null

        fun min(ms: Long) = (ms / 60_000L).toInt()
        val topSongs = valid.groupBy { it.song.id }.map { (_, l) -> RecapSong(l.first().song, l.size, min(l.sumOf { it.playMs })) }
            .sortedWith(compareByDescending<RecapSong> { it.plays }.thenByDescending { it.minutes }).take(5)
        val byArtist = HashMap<String, MutableList<Play>>()
        valid.forEach { p -> artistsOf(p).forEach { byArtist.getOrPut(it) { ArrayList() }.add(p) } }
        val topArtists = byArtist.map { (n, l) -> RecapArtist(n, l.size, min(l.sumOf { it.playMs })) }
            .sortedWith(compareByDescending<RecapArtist> { it.plays }.thenByDescending { it.minutes }).take(5)
        val msPerDay = LongArray(month.lengthOfMonth())
        valid.forEach { msPerDay[dt(it.playedAt).dayOfMonth - 1] += it.playMs }
        val busiest = msPerDay.indices.maxByOrNull { msPerDay[it] }
        val hourMin = IntArray(24)
        valid.forEach { hourMin[dt(it.playedAt).hour] += min(it.playMs) }

        // sessions: listens under 30 minutes apart are one session
        var sessions = 0
        var lastEnd = Long.MIN_VALUE
        valid.sortedBy { it.playedAt }.forEach { p -> if (lastEnd == Long.MIN_VALUE || p.playedAt - lastEnd > 30 * 60_000L) sessions++; lastEnd = p.playedAt + p.playMs }
        val avgSession = if (sessions > 0) totalMin / sessions else 0
        fun pct(a: Int, b: Int) = if (b <= 0) 0 else a * 100 / b
        val night = (22..23).sumOf { hourMin[it] } + (0..3).sumOf { hourMin[it] }
        val early = (5..8).sumOf { hourMin[it] }
        val personality = when {
            avgSession >= 45 -> "The Marathoner" to "Your listening sessions averaged $avgSession minutes. You settle in and stay."
            pct(topArtists.firstOrNull()?.plays ?: 0, valid.size) >= 35 -> "The Loyalist" to "${pct(topArtists.first().plays, valid.size)}% of your listens were one artist. You know who you love."
            pct(topSongs.firstOrNull()?.plays ?: 0, valid.size) >= 12 -> "The Repeater" to "One song made up ${pct(topSongs.first().plays, valid.size)}% of your listens. When it clicks, it clicks."
            pct(night, totalMin) >= 40 -> "The Night Owl" to "${pct(night, totalMin)}% of your listening happened between 10 pm and 4 am."
            pct(early, totalMin) >= 35 -> "The Early Bird" to "${pct(early, totalMin)}% of your listening happened between 5 and 9 in the morning."
            pct(artistSet.size, valid.size) >= 50 -> "The Explorer" to "You heard ${pct(artistSet.size, valid.size)} different artists for every 100 listens."
            else -> "The Balanced Listener" to "A steady mix: no single artist, song or hour took over your month."
        }
        return DesktopRecap(
            month = month, isFinal = now.toLocalDate().isAfter(month.atEndOfMonth()), totalMinutes = totalMin, plays = valid.size,
            songs = songCount, artists = artistSet.size, topSongs = topSongs, topArtists = topArtists,
            busiestDay = busiest?.let { month.atDay(it + 1) }, busiestMinutes = busiest?.let { min(msPerDay[it]) } ?: 0,
            daily = msPerDay.map { min(it) }, personality = personality,
        )
    }
}

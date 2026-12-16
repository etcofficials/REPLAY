// Recommend.kt
// REPLAY for Windows (ETC Labs). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.data

import com.etclabs.replay.desktop.media.Search
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** a recommendation row: its title, the song it grew from (if any), and real songs from the catalogue */
data class RecRow(val title: String, val seed: Song?, val songs: List<Song>)

/**
 * Suggestions on Windows, the same idea as REPLAY Intelligence on Android and from the same synced history: the songs
 * this account plays most (the last 30 days, then likes), each seed's catalogue radio, with songs already heard often,
 * already liked or by artists the person keeps skipping left out, and at most two per artist so one artist can't fill a
 * row. Worked out on demand when Home opens, cached for six hours; nothing runs in the background and nothing is invented:
 * with no history there are no suggestions.
 */
object Recommend {
    private val lock = Mutex()
    private var cache: Pair<Long, List<RecRow>>? = null
    private const val TtlMs = 6 * 3_600_000L

    /** the seeds: most played in the last 30 days, then recent likes, three at most, one per artist */
    fun seeds(history: List<Play>, liked: List<Song>, now: Long = System.currentTimeMillis()): List<Song> {
        val recent = history.filter { now - it.playedAt < 30L * 86_400_000L }
        val byPlays = recent.groupBy { it.song.id }.entries.sortedByDescending { it.value.size }.map { it.value.first().song }
        return (byPlays + liked).distinctBy { it.id }.distinctBy { it.artist.lowercase() }.take(3)
    }

    /** what's left of a radio once known songs are taken out, two per artist at most */
    fun filter(candidates: List<Song>, heardOften: Set<String>, liked: Set<String>, limit: Int = 16): List<Song> {
        val perArtist = HashMap<String, Int>()
        return candidates.asSequence()
            .filter { it.id !in heardOften && it.id !in liked }
            .distinctBy { it.id }
            .filter { s -> val k = s.artist.lowercase(); (perArtist[k] ?: 0) < 2 && run { perArtist[k] = (perArtist[k] ?: 0) + 1; true } }
            .take(limit).toList()
    }

    suspend fun rows(refresh: Boolean = false): List<RecRow> = lock.withLock {
        if (!refresh) cache?.let { (at, rows) -> if (System.currentTimeMillis() - at < TtlMs) return@withLock rows }
        val history = Library.history.value
        val liked = Library.liked.value
        val seeds = seeds(history, liked)
        if (seeds.isEmpty()) return@withLock emptyList()
        val heardOften = history.groupBy { it.song.id }.filterValues { it.size >= 3 }.keys
        val likedIds = liked.map { it.id }.toSet()
        val radios = withContext(Dispatchers.IO) { coroutineScope { seeds.map { s -> async { s to runCatching { Search.radio(s) }.getOrDefault(emptyList()) } }.awaitAll() } }
        val all = filter(radios.flatMap { it.second }.shuffled(java.util.Random(System.currentTimeMillis() / TtlMs)), heardOften, likedIds, limit = 20)
        val rows = buildList {
            if (all.isNotEmpty()) add(RecRow("Suggested for you", null, all))
            radios.forEach { (seed, radio) ->
                val songs = filter(radio, heardOften + all.take(8).map { it.id }, likedIds, limit = 12)
                if (songs.size >= 4) add(RecRow("Because you play ${seed.artist}", seed, songs))
            }
        }
        if (rows.isNotEmpty()) cache = System.currentTimeMillis() to rows
        rows
    }
}

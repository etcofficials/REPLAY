// BlendTaste.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.blend

import com.mochyy.mochymusic.db.MusicDatabase
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.max

/**
 * The taste summary one listener shares with a Blend, built only from their own listening on this phone. The format
 * is the one the Windows app builds too (docs/etc/BLEND.md):
 *   songs   up to 150 { id, w 0..1, song } ranked by how much they're really listened to
 *   artists up to 60  { key, name, w 0..1 }
 *   skip    up to 300 song ids the listener turned down, so the Blend leaves them out
 * A song's weight grows with time listened, repeats, recency and a like; a song mostly skipped early counts for less.
 * Nothing about when or where anything was played leaves the phone.
 */
object BlendTaste {
    private const val DayMs = 86_400_000L
    private const val WindowDays = 90

    private class Stat(val id: String) {
        var plays = 0
        var ms = 0L
        var last = 0L
        var liked = false
        var likedAt = 0L
        var duration = 0
        var title = ""
        var thumbnail: String? = null
        var albumId: String? = null
        var albumName: String? = null
        var explicit = false
        val artists = mutableListOf<Pair<String?, String>>()
        var score = 0.0
    }

    fun build(database: MusicDatabase, notRecommended: Set<String>, dislikedArtists: Set<String>): JSONObject {
        val db = database.openHelper.readableDatabase
        val now = System.currentTimeMillis()
        val since = now - WindowDays * DayMs
        val stats = HashMap<String, Stat>()

        db.query(
            "SELECT e.songId, COUNT(*), COALESCE(SUM(e.playTime), 0), MAX(e.timestamp) FROM event e JOIN song s ON s.id = e.songId " +
                "WHERE e.timestamp >= ? AND s.isLocal = 0 GROUP BY e.songId",
            arrayOf<Any?>(since),
        ).use { c ->
            while (c.moveToNext()) stats.getOrPut(c.getString(0)) { Stat(c.getString(0)) }.apply {
                plays = c.getInt(1); ms = c.getLong(2); last = c.getLong(3)
            }
        }
        db.query("SELECT id, COALESCE(likedDate, 0) FROM song WHERE liked = 1 AND isLocal = 0", emptyArray<Any?>()).use { c ->
            while (c.moveToNext()) stats.getOrPut(c.getString(0)) { Stat(c.getString(0)) }.apply { liked = true; likedAt = c.getLong(1) }
        }
        if (stats.isEmpty()) return JSONObject().put("songs", JSONArray()).put("artists", JSONArray()).put("skip", skipOf(notRecommended))

        // song details, in batches the SQLite argument limit allows
        stats.keys.chunked(400).forEach { ids ->
            val marks = ids.joinToString(",") { "?" }
            val args = arrayOf<Any?>(*ids.toTypedArray())
            db.query("SELECT id, title, duration, thumbnailUrl, albumId, albumName, explicit FROM song WHERE id IN ($marks)", args).use { c ->
                while (c.moveToNext()) stats[c.getString(0)]?.apply {
                    title = c.getString(1).orEmpty(); duration = c.getInt(2)
                    thumbnail = if (c.isNull(3)) null else c.getString(3)
                    albumId = if (c.isNull(4)) null else c.getString(4)
                    albumName = if (c.isNull(5)) null else c.getString(5)
                    explicit = c.getInt(6) == 1
                }
            }
            db.query(
                "SELECT m.songId, a.id, a.name FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE m.songId IN ($marks) ORDER BY m.songId, m.position",
                args,
            ).use { c ->
                while (c.moveToNext()) stats[c.getString(0)]?.artists?.add(c.getString(1) to c.getString(2).orEmpty())
            }
        }

        for (s in stats.values) {
            val recentAt = max(s.last, s.likedAt)
            val recency = if (recentAt <= 0L) 0.0 else (1.0 - ((now - recentAt).toDouble() / (WindowDays * DayMs))).coerceIn(0.0, 1.0)
            var score = ln(1.0 + s.plays) + 0.5 * ln(1.0 + s.ms / 60_000.0) + 0.5 * recency + if (s.liked) 1.0 else 0.0
            // played often but mostly cut short: a song this listener keeps skipping
            if (s.plays >= 2 && s.duration > 0 && s.ms.toDouble() / s.plays < 0.3 * s.duration * 1000.0 && !s.liked) score *= 0.3
            s.score = score
        }

        val skipped = notRecommended + stats.values.filter { s -> s.artists.firstOrNull()?.second?.lowercase() in dislikedArtists }.map { it.id }
        val ranked = stats.values.filter { it.title.isNotBlank() && it.id !in skipped }.sortedByDescending { it.score }.take(150)
        val top = ranked.firstOrNull()?.score?.takeIf { it > 0 } ?: 1.0
        val songs = JSONArray()
        ranked.forEach { s ->
            val artists = JSONArray()
            s.artists.forEach { (id, name) -> artists.put(JSONObject().put("id", id ?: JSONObject.NULL).put("name", name)) }
            songs.put(
                JSONObject().put("id", s.id).put("w", round(s.score / top)).put(
                    "song",
                    JSONObject().put("id", s.id).put("title", s.title).put("duration", s.duration)
                        .put("thumbnail_url", s.thumbnail ?: JSONObject.NULL).put("album_id", s.albumId ?: JSONObject.NULL)
                        .put("album_name", s.albumName ?: JSONObject.NULL).put("explicit", s.explicit).put("artists", artists),
                ),
            )
        }

        // artists from every listened song, not just the top 150
        val byArtist = HashMap<String, Pair<String, Double>>()
        stats.values.filter { it.id !in skipped }.forEach { s ->
            val name = s.artists.firstOrNull()?.second?.takeIf { it.isNotBlank() } ?: return@forEach
            val key = name.lowercase()
            if (key in dislikedArtists) return@forEach
            val (n, w) = byArtist[key] ?: (name to 0.0)
            byArtist[key] = n to (w + s.score)
        }
        val topArtists = byArtist.entries.sortedByDescending { it.value.second }.take(60)
        val topArtist = topArtists.firstOrNull()?.value?.second?.takeIf { it > 0 } ?: 1.0
        val artists = JSONArray()
        topArtists.forEach { (key, v) -> artists.put(JSONObject().put("key", key).put("name", v.first).put("w", round(v.second / topArtist))) }

        return JSONObject().put("songs", songs).put("artists", artists).put("skip", skipOf(skipped))
    }

    private fun skipOf(ids: Set<String>) = JSONArray().apply { ids.take(300).forEach { put(it) } }

    private fun round(v: Double) = Math.round(v * 1000.0) / 1000.0
}

// LocalLibrary.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.sync

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.db.entities.SongArtistMap
import com.mochyy.mochymusic.db.entities.SongEntity
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/** one syncable thing as it is on this phone: [identity] is what counts as a change, [payload] what's sent */
data class LocalRecord(val kind: SyncKind, val key: String, val entityTime: Long?, val payload: JSONObject, val identity: String) {
    val hash: String get() = sha256(identity)
}

/** a play on this phone not yet sent up */
data class LocalPlay(val localId: Long, val song: JSONObject, val playedAt: Long, val playMs: Long)

internal fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/**
 * Reads the parts of Mochy's library REPLAY Cloud carries and writes cloud records back into it. Only songs from
 * online sources travel: a local file's id is a path on one phone and means nothing on another, so local songs,
 * local albums and local artists stay out (playlists keep their other songs).
 */
class LocalLibrary(private val database: MusicDatabase) {

    private val db get() = database.openHelper.readableDatabase

    private inline fun <T> query(sql: String, args: Array<Any?> = emptyArray(), read: (Cursor) -> T): T = db.query(sql, args).use(read)

    // ---- reading

    /** song metadata as the cloud keeps it, artists in their order */
    private fun songs(ids: Collection<String>): Map<String, JSONObject> {
        if (ids.isEmpty()) return emptyMap()
        val out = HashMap<String, JSONObject>()
        val artists = HashMap<String, JSONArray>()
        ids.distinct().chunked(400).forEach { chunk ->
            val marks = chunk.joinToString(",") { "?" }
            val args: Array<Any?> = chunk.toTypedArray()
            query("SELECT sam.songId, a.id, a.name FROM song_artist_map sam JOIN artist a ON a.id = sam.artistId WHERE sam.songId IN ($marks) ORDER BY sam.songId, sam.position", args) { c ->
                while (c.moveToNext()) artists.getOrPut(c.getString(0)) { JSONArray() }.put(JSONObject().put("id", c.getString(1)).put("name", c.getString(2)))
            }
            query("SELECT id, title, duration, thumbnailUrl, albumId, albumName, explicit, isVideo FROM song WHERE id IN ($marks) AND isLocal = 0", args) { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    out[id] = JSONObject()
                        .put("id", id).put("title", c.getString(1)).put("duration", c.getInt(2))
                        .put("thumbnail_url", c.stringOrNull(3)).put("album_id", c.stringOrNull(4)).put("album_name", c.stringOrNull(5))
                        .put("explicit", c.getInt(6) == 1).put("is_video", c.getInt(7) == 1)
                        .put("artists", artists[id] ?: JSONArray())
                }
            }
        }
        return out
    }

    fun favorites(): List<LocalRecord> {
        val rows = query("SELECT id, likedDate FROM song WHERE liked = 1 AND isLocal = 0") { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to c.longOrNull(1)) }
        }
        val meta = songs(rows.map { it.first })
        return rows.mapNotNull { (id, likedAt) ->
            val song = meta[id] ?: return@mapNotNull null
            LocalRecord(SyncKind.FAVORITE, id, likedAt, JSONObject().put("song", song).put("liked_at", likedAt ?: JSONObject.NULL), "liked:${likedAt ?: 0}")
        }
    }

    fun savedAlbums(): List<LocalRecord> {
        val artists = HashMap<String, JSONArray>()
        query("SELECT aam.albumId, a.id, a.name FROM album_artist_map aam JOIN artist a ON a.id = aam.artistId JOIN album al ON al.id = aam.albumId WHERE al.bookmarkedAt IS NOT NULL ORDER BY aam.albumId, aam.`order`") { c ->
            while (c.moveToNext()) artists.getOrPut(c.getString(0)) { JSONArray() }.put(JSONObject().put("id", c.getString(1)).put("name", c.getString(2)))
        }
        return query("SELECT id, title, year, thumbnailUrl, playlistId, bookmarkedAt, songCount, duration, explicit FROM album WHERE bookmarkedAt IS NOT NULL AND isLocal = 0") { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val savedAt = c.longOrNull(5)
                    val album = JSONObject()
                        .put("title", c.getString(1)).put("year", c.intOrNull(2) ?: JSONObject.NULL).put("thumbnail_url", c.stringOrNull(3))
                        .put("playlist_id", c.stringOrNull(4)).put("song_count", c.getInt(6)).put("duration", c.getInt(7))
                        .put("explicit", c.getInt(8) == 1).put("artists", artists[id] ?: JSONArray())
                    add(LocalRecord(SyncKind.ALBUM, id, savedAt, JSONObject().put("album", album).put("saved_at", savedAt ?: JSONObject.NULL), "saved:${savedAt ?: 0}"))
                }
            }
        }
    }

    fun savedArtists(): List<LocalRecord> =
        query("SELECT id, name, thumbnailUrl, channelId, bookmarkedAt FROM artist WHERE bookmarkedAt IS NOT NULL AND isLocal = 0") { c ->
            buildList {
                while (c.moveToNext()) {
                    val savedAt = c.longOrNull(4)
                    val artist = JSONObject().put("name", c.getString(1)).put("thumbnail_url", c.stringOrNull(2)).put("channel_id", c.stringOrNull(3))
                    add(LocalRecord(SyncKind.ARTIST, c.getString(0), savedAt, JSONObject().put("artist", artist).put("saved_at", savedAt ?: JSONObject.NULL), "saved:${savedAt ?: 0}"))
                }
            }
        }

    fun playlists(): List<LocalRecord> {
        val tracks = HashMap<String, MutableList<Pair<String, String?>>>()
        query("SELECT psm.playlistId, psm.songId, psm.setVideoId FROM playlist_song_map psm JOIN song s ON s.id = psm.songId WHERE s.isLocal = 0 ORDER BY psm.playlistId, psm.position") { c ->
            while (c.moveToNext()) tracks.getOrPut(c.getString(0)) { mutableListOf() }.add(c.getString(1) to c.stringOrNull(2))
        }
        val meta = songs(tracks.values.flatten().map { it.first })
        return query("SELECT id, name, browseId, description, thumbnailUrl, isEditable, bookmarkedAt, createdAt, lastUpdateTime FROM playlist WHERE id NOT LIKE 'LP\\_%' ESCAPE '\\'") { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val list = tracks[id].orEmpty().filter { meta.containsKey(it.first) }
                    val trackJson = JSONArray().apply {
                        list.forEach { (songId, setVideoId) -> put(JSONObject().put("song_id", songId).put("set_video_id", setVideoId).put("song", meta[songId])) }
                    }
                    val payload = JSONObject()
                        .put("name", c.getString(1)).put("browse_id", c.stringOrNull(2)).put("description", c.stringOrNull(3))
                        .put("thumbnail_url", c.stringOrNull(4)).put("is_editable", c.getInt(5) == 1)
                        .put("bookmarked_at", c.longOrNull(6) ?: JSONObject.NULL).put("created_at", c.longOrNull(7) ?: JSONObject.NULL)
                        .put("tracks", trackJson)
                    val identity = listOf(c.getString(1), c.stringOrNull(2), c.stringOrNull(3), c.getInt(5), c.longOrNull(6), list.joinToString("|") { "${it.first}/${it.second}" }).joinToString("\u0001")
                    add(LocalRecord(SyncKind.PLAYLIST, id, c.longOrNull(8), payload, identity))
                }
            }
        }
    }

    /** plays after [afterId], oldest first; local songs stay out */
    fun playsAfter(afterId: Long, limit: Int): List<LocalPlay> {
        val rows = query("SELECT e.id, e.songId, e.timestamp, e.playTime FROM event e JOIN song s ON s.id = e.songId WHERE e.id > ? AND s.isLocal = 0 ORDER BY e.id LIMIT ?", arrayOf(afterId, limit)) { c ->
            buildList { while (c.moveToNext()) add(listOf(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3))) }
        }
        val meta = songs(rows.map { it[1] as String })
        return rows.mapNotNull { r -> meta[r[1] as String]?.let { LocalPlay(r[0] as Long, it, r[2] as Long, r[3] as Long) } }
    }

    fun newestEventId(): Long = query("SELECT COALESCE(MAX(id), 0) FROM event") { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun counts(): Map<SyncKind, Int> = mapOf(
        SyncKind.FAVORITE to query("SELECT COUNT(*) FROM song WHERE liked = 1 AND isLocal = 0") { if (it.moveToFirst()) it.getInt(0) else 0 },
        SyncKind.PLAYLIST to query("SELECT COUNT(*) FROM playlist WHERE id NOT LIKE 'LP\\_%' ESCAPE '\\'") { if (it.moveToFirst()) it.getInt(0) else 0 },
        SyncKind.ALBUM to query("SELECT COUNT(*) FROM album WHERE bookmarkedAt IS NOT NULL AND isLocal = 0") { if (it.moveToFirst()) it.getInt(0) else 0 },
        SyncKind.ARTIST to query("SELECT COUNT(*) FROM artist WHERE bookmarkedAt IS NOT NULL AND isLocal = 0") { if (it.moveToFirst()) it.getInt(0) else 0 },
    )

    // ---- writing (all inside one Room transaction per batch, so the library screens refresh once)

    suspend fun write(block: Writer.() -> Unit) {
        database.withTransaction { Writer(this).block() }
    }

    inner class Writer(private val dao: MusicDatabase) {
        private val sql get() = database.openHelper.writableDatabase

        /** the song and its artists, added only when this phone doesn't have them yet */
        fun ensureSong(song: JSONObject) {
            val id = song.optString("id").ifBlank { return }
            dao.insert(
                SongEntity(
                    id = id,
                    title = song.optString("title").ifBlank { id },
                    duration = song.optInt("duration", -1),
                    thumbnailUrl = song.stringOrNull("thumbnail_url"),
                    albumId = song.stringOrNull("album_id"),
                    albumName = song.stringOrNull("album_name"),
                    explicit = song.optBoolean("explicit"),
                    isVideo = song.optBoolean("is_video"),
                ),
            )
            val artists = song.optJSONArray("artists") ?: return
            for (i in 0 until artists.length()) {
                val artist = artists.optJSONObject(i) ?: continue
                val artistId = artist.optString("id").ifBlank { continue }
                dao.insert(ArtistEntity(id = artistId, name = artist.optString("name").ifBlank { artistId }))
                dao.insert(SongArtistMap(songId = id, artistId = artistId, position = i))
            }
        }

        fun setLiked(songId: String, likedAt: Long?, song: JSONObject?) {
            song?.let(::ensureSong)
            val at = likedAt ?: System.currentTimeMillis()
            // the same change Mochy's own like makes: liked, its time, and into the library if it wasn't
            sql.execSQL(
                "UPDATE song SET liked = 1, likedDate = ?, addedByLike = CASE WHEN inLibrary IS NULL THEN 1 ELSE addedByLike END, inLibrary = COALESCE(inLibrary, ?) WHERE id = ?",
                arrayOf<Any?>(at, at, songId),
            )
        }

        fun setUnliked(songId: String) {
            sql.execSQL("UPDATE song SET liked = 0, likedDate = NULL WHERE id = ?", arrayOf<Any?>(songId))
        }

        fun setAlbumSaved(albumId: String, savedAt: Long?, album: JSONObject?) {
            if (album != null) {
                val values = ContentValues().apply {
                    put("id", albumId); put("title", album.optString("title").ifBlank { albumId })
                    album.intOrNull("year")?.let { put("year", it) }
                    put("thumbnailUrl", album.stringOrNull("thumbnail_url")); put("playlistId", album.stringOrNull("playlist_id"))
                    put("songCount", album.optInt("song_count")); put("duration", album.optInt("duration"))
                    put("explicit", if (album.optBoolean("explicit")) 1 else 0)
                    put("lastUpdateTime", System.currentTimeMillis())
                    put("isLocal", 0); put("isUploaded", 0)
                }
                sql.insert("album", SQLiteDatabase.CONFLICT_IGNORE, values)
                val artists = album.optJSONArray("artists")
                if (artists != null) for (i in 0 until artists.length()) {
                    val artist = artists.optJSONObject(i) ?: continue
                    val artistId = artist.optString("id").ifBlank { continue }
                    dao.insert(ArtistEntity(id = artistId, name = artist.optString("name").ifBlank { artistId }))
                    sql.execSQL("INSERT OR IGNORE INTO album_artist_map (albumId, artistId, `order`) VALUES (?, ?, ?)", arrayOf<Any?>(albumId, artistId, i))
                }
            }
            sql.execSQL("UPDATE album SET bookmarkedAt = ? WHERE id = ?", arrayOf<Any?>(savedAt ?: System.currentTimeMillis(), albumId))
        }

        fun setAlbumUnsaved(albumId: String) {
            sql.execSQL("UPDATE album SET bookmarkedAt = NULL WHERE id = ?", arrayOf<Any?>(albumId))
        }

        fun setArtistSaved(artistId: String, savedAt: Long?, artist: JSONObject?) {
            if (artist != null) {
                dao.insert(
                    ArtistEntity(
                        id = artistId,
                        name = artist.optString("name").ifBlank { artistId },
                        thumbnailUrl = artist.stringOrNull("thumbnail_url"),
                        channelId = artist.stringOrNull("channel_id"),
                    ),
                )
            }
            sql.execSQL("UPDATE artist SET bookmarkedAt = ? WHERE id = ?", arrayOf<Any?>(savedAt ?: System.currentTimeMillis(), artistId))
        }

        fun setArtistUnsaved(artistId: String) {
            sql.execSQL("UPDATE artist SET bookmarkedAt = NULL WHERE id = ?", arrayOf<Any?>(artistId))
        }

        /** creates or rewrites a playlist and its songs from the cloud; local songs already in it stay where they were */
        fun putPlaylist(id: String, payload: JSONObject) {
            val exists = sql.query("SELECT 1 FROM playlist WHERE id = ?", arrayOf<Any?>(id)).use { it.moveToFirst() }
            if (!exists) {
                dao.insert(
                    PlaylistEntity(
                        id = id,
                        name = payload.optString("name").ifBlank { "Playlist" },
                        browseId = payload.stringOrNull("browse_id"),
                        createdAt = payload.longOrNull("created_at")?.let(::localTime) ?: LocalDateTime.now(),
                        lastUpdateTime = LocalDateTime.now(),
                        isEditable = payload.optBoolean("is_editable", true),
                        bookmarkedAt = payload.longOrNull("bookmarked_at")?.let(::localTime),
                        thumbnailUrl = payload.stringOrNull("thumbnail_url"),
                        description = payload.stringOrNull("description"),
                    ),
                )
            } else {
                sql.execSQL(
                    "UPDATE playlist SET name = ?, browseId = ?, description = ?, isEditable = ?, bookmarkedAt = ?, lastUpdateTime = ? WHERE id = ?",
                    arrayOf<Any?>(
                        payload.optString("name").ifBlank { "Playlist" }, payload.stringOrNull("browse_id"), payload.stringOrNull("description"),
                        if (payload.optBoolean("is_editable", true)) 1 else 0, payload.longOrNull("bookmarked_at"), System.currentTimeMillis(), id,
                    ),
                )
            }
            val tracks = payload.optJSONArray("tracks") ?: JSONArray()
            // local files in the playlist aren't in the cloud copy, so they're kept and put after the online songs
            val localOnes = sql.query(
                "SELECT psm.songId, psm.setVideoId FROM playlist_song_map psm JOIN song s ON s.id = psm.songId WHERE psm.playlistId = ? AND s.isLocal = 1 ORDER BY psm.position",
                arrayOf<Any?>(id),
            ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.stringOrNull(1)) } }
            sql.execSQL("DELETE FROM playlist_song_map WHERE playlistId = ?", arrayOf<Any?>(id))
            var position = 0
            for (i in 0 until tracks.length()) {
                val track = tracks.optJSONObject(i) ?: continue
                val songId = track.optString("song_id").ifBlank { continue }
                track.optJSONObject("song")?.let { ensureSong(it.put("id", songId)) }
                dao.insert(PlaylistSongMap(playlistId = id, songId = songId, position = position++, setVideoId = track.stringOrNull("set_video_id")))
            }
            localOnes.forEach { (songId, setVideoId) -> dao.insert(PlaylistSongMap(playlistId = id, songId = songId, position = position++, setVideoId = setVideoId)) }
        }

        fun deletePlaylist(id: String) {
            sql.execSQL("DELETE FROM playlist WHERE id = ?", arrayOf<Any?>(id))
        }

        /** a play from another device, into this phone's history; returns its local event id */
        fun addPlay(song: JSONObject, playedAt: Long, playMs: Long): Long {
            ensureSong(song)
            val songId = song.optString("id")
            val values = ContentValues().apply { put("songId", songId); put("timestamp", playedAt); put("playTime", playMs) }
            val rowId = sql.insert("event", SQLiteDatabase.CONFLICT_NONE, values)
            sql.execSQL("UPDATE song SET totalPlayTime = totalPlayTime + ? WHERE id = ?", arrayOf<Any?>(playMs, songId))
            return rowId
        }
    }

    // a playlist with the same name and exactly the same songs, made separately on another phone, counts as the same one
    fun sameLocalPlaylist(payload: JSONObject): String? {
        val name = payload.optString("name")
        val wanted = payload.optJSONArray("tracks")?.let { t -> (0 until t.length()).mapNotNull { t.optJSONObject(it)?.optString("song_id") } }.orEmpty()
        val candidates = query("SELECT id FROM playlist WHERE name = ?", arrayOf(name)) { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        return candidates.firstOrNull { id ->
            query("SELECT psm.songId FROM playlist_song_map psm JOIN song s ON s.id = psm.songId WHERE psm.playlistId = ? AND s.isLocal = 0 ORDER BY psm.position", arrayOf(id)) { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            } == wanted
        }
    }

    private fun localTime(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneOffset.UTC)
}

internal fun Cursor.stringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
internal fun Cursor.longOrNull(i: Int): Long? = if (isNull(i)) null else getLong(i)
internal fun Cursor.intOrNull(i: Int): Int? = if (isNull(i)) null else getInt(i)
internal fun JSONObject.stringOrNull(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }
internal fun JSONObject.longOrNull(name: String): Long? = if (isNull(name) || !has(name)) null else optLong(name)
internal fun JSONObject.intOrNull(name: String): Int? = if (isNull(name) || !has(name)) null else optInt(name)

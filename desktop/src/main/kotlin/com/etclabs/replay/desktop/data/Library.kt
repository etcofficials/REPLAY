// Library.kt
// REPLAY for Windows (ETC Labs). The listener's library: REPLAY Cloud's tables when signed in (the same rows the
// Android app syncs), cached on this PC so it opens offline. Changes made offline wait in a queue and go up later.

package com.etclabs.replay.desktop.data

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/** a song in REPLAY Cloud's format: { id, title, duration, thumbnail_url, album_id, album_name, explicit, artists: [{id, name}] } */
@Immutable
data class Song(
    val id: String,
    val title: String,
    val artists: List<Pair<String?, String>>,
    val duration: Int,
    val thumbnail: String?,
    val albumId: String? = null,
    val albumName: String? = null,
    val explicit: Boolean = false,
) {
    val artist: String get() = artists.joinToString(", ") { it.second }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("duration", duration)
        .put("thumbnail_url", thumbnail ?: JSONObject.NULL).put("album_id", albumId ?: JSONObject.NULL)
        .put("album_name", albumName ?: JSONObject.NULL).put("explicit", explicit)
        .put("artists", JSONArray().apply { artists.forEach { (id, n) -> put(JSONObject().put("id", id ?: JSONObject.NULL).put("name", n)) } })

    companion object {
        fun fromJson(j: JSONObject?): Song? {
            j ?: return null
            val id = j.optString("id").takeIf { it.isNotBlank() } ?: return null
            val a = j.optJSONArray("artists")
            return Song(
                id = id, title = j.optString("title"),
                artists = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }.map { (it.optString("id").takeIf { s -> s.isNotBlank() && s != "null" }) to it.optString("name") },
                duration = j.optInt("duration", 0),
                thumbnail = j.optString("thumbnail_url").takeIf { it.isNotBlank() && it != "null" },
                albumId = j.optString("album_id").takeIf { it.isNotBlank() && it != "null" },
                albumName = j.optString("album_name").takeIf { it.isNotBlank() && it != "null" },
                explicit = j.optBoolean("explicit"),
            )
        }
    }
}

@Immutable
data class Playlist(val id: String, val name: String, val thumbnail: String?, val songs: List<Song>)

@Immutable
data class Saved(val id: String, val title: String, val subtitle: String, val thumbnail: String?)

@Immutable
data class Play(val song: Song, val playedAt: Long, val playMs: Long)

object Library {
    private val file = AppDirs.file("library.json")
    private val lock = Mutex()

    private val _liked = MutableStateFlow<List<Song>>(emptyList())
    val liked: StateFlow<List<Song>> = _liked.asStateFlow()
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()
    private val _albums = MutableStateFlow<List<Saved>>(emptyList())
    val albums: StateFlow<List<Saved>> = _albums.asStateFlow()
    private val _artists = MutableStateFlow<List<Saved>>(emptyList())
    val artists: StateFlow<List<Saved>> = _artists.asStateFlow()
    private val _history = MutableStateFlow<List<Play>>(emptyList())
    val history: StateFlow<List<Play>> = _history.asStateFlow()
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()
    private val pending = JSONArray()

    val deviceId: String by lazy {
        Settings.get("device_id", "").ifBlank { "windows-" + UUID.randomUUID().toString().take(12) }.also { Settings.put("device_id", it) }
    }

    init { load() }

    fun isLiked(id: String) = _liked.value.any { it.id == id }

    // ---- local cache

    private fun load() = runCatching {
        val j = JSONObject(file.readText())
        _liked.value = j.optJSONArray("liked").songs()
        _playlists.value = j.optJSONArray("playlists")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Playlist(it.getString("id"), it.optString("name"), it.optString("thumb").takeIf { t -> t.isNotBlank() }, it.optJSONArray("songs").songs()) } }.orEmpty()
        _albums.value = j.optJSONArray("albums").saved()
        _artists.value = j.optJSONArray("artists").saved()
        _history.value = j.optJSONArray("history")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { p -> Song.fromJson(p.optJSONObject("song"))?.let { Play(it, p.optLong("at"), p.optLong("ms")) } } }.orEmpty()
        j.optJSONArray("pending")?.let { a -> for (i in 0 until a.length()) pending.put(a.get(i)) }
    }

    private fun persist() = runCatching {
        val j = JSONObject()
            .put("liked", JSONArray().apply { _liked.value.forEach { put(it.toJson()) } })
            .put("playlists", JSONArray().apply { _playlists.value.forEach { p -> put(JSONObject().put("id", p.id).put("name", p.name).put("thumb", p.thumbnail ?: "").put("songs", JSONArray().apply { p.songs.forEach { put(it.toJson()) } })) } })
            .put("albums", JSONArray().apply { _albums.value.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("subtitle", it.subtitle).put("thumb", it.thumbnail ?: "")) } })
            .put("artists", JSONArray().apply { _artists.value.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("subtitle", it.subtitle).put("thumb", it.thumbnail ?: "")) } })
            .put("history", JSONArray().apply { _history.value.take(800).forEach { put(JSONObject().put("song", it.song.toJson()).put("at", it.playedAt).put("ms", it.playMs)) } })
            .put("pending", pending)
        file.writeText(j.toString())
    }

    private fun JSONArray?.songs(): List<Song> = this?.let { a -> (0 until a.length()).mapNotNull { Song.fromJson(a.optJSONObject(it)) } }.orEmpty()
    private fun JSONArray?.saved(): List<Saved> = this?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Saved(it.getString("id"), it.optString("title"), it.optString("subtitle"), it.optString("thumb").takeIf { t -> t.isNotBlank() }) } }.orEmpty()

    // ---- REPLAY Cloud

    /** pulls the whole library from REPLAY Cloud and sends anything queued while offline */
    suspend fun sync(): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            val token = Account.token() ?: return@withContext false.also { _status.value = "Local mode" }
            runCatching {
                flushPending(token)
                val fav = get("/rest/v1/etc_favorites?select=song_id,song,liked_at&deleted_at=is.null&order=liked_at.desc.nullslast&limit=2000", token)
                _liked.value = (0 until fav.length()).mapNotNull { Song.fromJson(fav.getJSONObject(it).optJSONObject("song")) }
                val pls = get("/rest/v1/etc_playlists?select=playlist_id,name,thumbnail_url&deleted_at=is.null&order=updated_at.desc&limit=300", token)
                val ids = (0 until pls.length()).map { pls.getJSONObject(it).getString("playlist_id") }
                val tracks = HashMap<String, MutableList<Song>>()
                ids.chunked(40).forEach { chunk ->
                    val list = chunk.joinToString(",") { "\"" + it.replace("\"", "") + "\"" }
                    var offset = 0
                    while (true) {
                        val rows = get("/rest/v1/etc_playlist_tracks?select=playlist_id,position,song&playlist_id=in.($list)&order=playlist_id.asc,position.asc&limit=1000&offset=$offset", token)
                        for (i in 0 until rows.length()) {
                            val r = rows.getJSONObject(i)
                            Song.fromJson(r.optJSONObject("song"))?.let { tracks.getOrPut(r.getString("playlist_id")) { mutableListOf() }.add(it) }
                        }
                        if (rows.length() < 1000) break
                        offset += 1000
                    }
                }
                _playlists.value = (0 until pls.length()).map { pls.getJSONObject(it) }.map { p ->
                    val songs = tracks[p.getString("playlist_id")].orEmpty()
                    Playlist(p.getString("playlist_id"), p.optString("name"), p.optString("thumbnail_url").takeIf { it.isNotBlank() && it != "null" } ?: songs.firstOrNull()?.thumbnail, songs)
                }
                val al = get("/rest/v1/etc_saved_albums?select=album_id,album&deleted_at=is.null&order=saved_at.desc.nullslast&limit=500", token)
                _albums.value = (0 until al.length()).map { al.getJSONObject(it) }.map { r ->
                    val a = r.optJSONObject("album") ?: JSONObject()
                    val by = a.optJSONArray("artists")?.let { x -> (0 until x.length()).joinToString(", ") { x.getJSONObject(it).optString("name") } }.orEmpty()
                    Saved(r.getString("album_id"), a.optString("title"), by, a.optString("thumbnail_url").takeIf { it.isNotBlank() && it != "null" })
                }
                val ar = get("/rest/v1/etc_saved_artists?select=artist_id,artist&deleted_at=is.null&order=saved_at.desc.nullslast&limit=500", token)
                _artists.value = (0 until ar.length()).map { ar.getJSONObject(it) }.map { r ->
                    val a = r.optJSONObject("artist") ?: JSONObject()
                    Saved(r.getString("artist_id"), a.optString("name"), "Artist", a.optString("thumbnail_url").takeIf { it.isNotBlank() && it != "null" })
                }
                val hist = get("/rest/v1/etc_listening_history?select=song,played_at,play_ms&order=played_at.desc&limit=800", token)
                _history.value = (0 until hist.length()).map { hist.getJSONObject(it) }.mapNotNull { r ->
                    Song.fromJson(r.optJSONObject("song"))?.let { Play(it, runCatching { Instant.parse(r.getString("played_at").replace(" ", "T").let { s -> if (s.endsWith("Z") || s.contains('+')) s else s + "Z" }).toEpochMilli() }.getOrDefault(0L), r.optLong("play_ms")) }
                }
                persist()
                _status.value = "Synced"
                true
            }.getOrElse { _status.value = "Offline: showing the copy on this PC"; false }
        }
    }

    private suspend fun get(path: String, token: String): JSONArray {
        val r = Cloud.call("GET", path, token)
        if (!r.ok) throw Cloud.fail(r)
        return JSONArray(r.body)
    }

    private suspend fun flushPending(token: String) {
        while (pending.length() > 0) {
            val op = pending.getJSONObject(0)
            val r = Cloud.call("POST", op.getString("path"), token, op.getString("body"), mapOf("Prefer" to op.getString("prefer")))
            if (!r.ok && r.code !in 400..499) throw Cloud.fail(r)
            pending.remove(0)
        }
        persist()
    }

    /** send now if possible, else keep it for the next sync (offline queue) */
    private suspend fun send(path: String, body: String, prefer: String) {
        val token = Account.token()
        val ok = token != null && runCatching { Cloud.call("POST", path, token, body, mapOf("Prefer" to prefer)).ok }.getOrDefault(false)
        if (!ok && Account.session.value != null) {
            pending.put(JSONObject().put("path", path).put("body", body).put("prefer", prefer))
            persist()
        }
    }

    suspend fun setLiked(song: Song, on: Boolean) {
        _liked.value = if (on) listOf(song) + _liked.value.filter { it.id != song.id } else _liked.value.filter { it.id != song.id }
        persist()
        val now = Instant.now().toString()
        val row = JSONObject().put("song_id", song.id).put("song", song.toJson()).put("updated_at", now)
            .put("liked_at", if (on) now else JSONObject.NULL).put("deleted_at", if (on) JSONObject.NULL else now)
        send("/rest/v1/etc_favorites?on_conflict=user_id,song_id", JSONArray().put(row).toString(), "resolution=merge-duplicates,return=minimal")
    }

    /** a finished play: kept locally, and in REPLAY Cloud's history when signed in (Android shows it too) */
    suspend fun recordPlay(song: Song, playMs: Long) {
        if (playMs < 30_000) return
        // the test run never adds to anyone's listening history
        if (com.etclabs.replay.desktop.Autopilot.on) return
        val at = System.currentTimeMillis()
        _history.value = listOf(Play(song, at, playMs)) + _history.value.take(799)
        persist()
        val row = JSONObject().put("event_id", "win-" + UUID.randomUUID()).put("song_id", song.id).put("song", song.toJson())
            .put("played_at", Instant.ofEpochMilli(at).toString()).put("play_ms", playMs).put("device_id", deviceId)
        send("/rest/v1/etc_listening_history?on_conflict=user_id,event_id", JSONArray().put(row).toString(), "resolution=ignore-duplicates,return=minimal")
    }

    /** creates or replaces a playlist in REPLAY Cloud (the Android app picks it up on its next sync) */
    suspend fun savePlaylist(id: String?, name: String, songs: List<Song>): String {
        val pid = id ?: ("win_" + UUID.randomUUID().toString().replace("-", "").take(16))
        val p = JSONObject().put("playlist_id", pid).put("name", name).put("updated_at", Instant.now().toString()).put("origin_device", deviceId)
            .put("thumbnail_url", songs.firstOrNull()?.thumbnail ?: JSONObject.NULL)
        val tracks = JSONArray().apply { songs.forEach { put(JSONObject().put("song_id", it.id).put("song", it.toJson())) } }
        _playlists.value = listOf(Playlist(pid, name, songs.firstOrNull()?.thumbnail, songs)) + _playlists.value.filter { it.id != pid }
        persist()
        val token = Account.token() ?: return pid
        Cloud.call("POST", "/rest/v1/rpc/etc_put_playlist", token, JSONObject().put("p", p).put("tracks", tracks).toString())
        return pid
    }

    /** deletes a playlist here and in REPLAY Cloud (marked deleted, as Android does, so every device drops it on its next sync) */
    suspend fun deletePlaylist(id: String) {
        val gone = _playlists.value.firstOrNull { it.id == id } ?: return
        _playlists.value = _playlists.value.filter { it.id != id }
        persist()
        val token = Account.token() ?: return
        val now = Instant.now().toString()
        val p = JSONObject().put("playlist_id", id).put("name", gone.name).put("updated_at", now).put("deleted_at", now).put("origin_device", deviceId)
        runCatching { Cloud.call("POST", "/rest/v1/rpc/etc_put_playlist", token, JSONObject().put("p", p).put("tracks", JSONArray()).toString()) }
    }

    /** the most-played songs at this time of day over the last 60 days: the Daylist, only when there's enough history */
    fun daylist(hour: Int): List<Song> {
        val since = System.currentTimeMillis() - 60L * 86_400_000L
        val part = dayPart(hour)
        val counts = HashMap<String, Pair<Song, Int>>()
        _history.value.filter { it.playedAt >= since && dayPart(java.time.Instant.ofEpochMilli(it.playedAt).atZone(java.time.ZoneId.systemDefault()).hour) == part }
            .forEach { p -> counts[p.song.id] = p.song to ((counts[p.song.id]?.second ?: 0) + 1) }
        return counts.values.sortedByDescending { it.second }.map { it.first }.take(40).takeIf { it.size >= 8 } ?: emptyList()
    }

    fun dayPart(hour: Int) = when (hour) { in 5..11 -> 0; in 12..16 -> 1; in 17..21 -> 2; else -> 3 }

    fun recentSongs(limit: Int = 20): List<Song> = _history.value.map { it.song }.distinctBy { it.id }.take(limit)

    /** most-played artists from history, for the profile */
    fun topArtists(limit: Int = 6): List<Pair<String, Int>> =
        _history.value.groupingBy { it.song.artists.firstOrNull()?.second.orEmpty() }.eachCount().filterKeys { it.isNotBlank() }
            .entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }
}

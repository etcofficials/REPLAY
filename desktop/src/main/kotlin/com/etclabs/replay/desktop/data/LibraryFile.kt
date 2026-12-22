// LibraryFile.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** the library file Settings exports and imports: liked songs and playlists, as JSON */
object LibraryFile {
    /** writes the file; returns (liked songs, playlists) written */
    suspend fun export(file: File): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val liked = Library.liked.value
        val playlists = Library.playlists.value
        val json = JSONObject()
            .put("app", "REPLAY").put("kind", "library").put("version", 1).put("exported", System.currentTimeMillis())
            .put("liked", JSONArray().apply { liked.forEach { put(it.toJson()) } })
            .put("playlists", JSONArray().apply {
                playlists.forEach { p -> put(JSONObject().put("name", p.name).put("songs", JSONArray().apply { p.songs.forEach { put(it.toJson()) } })) }
            })
        file.writeText(json.toString(2))
        liked.size to playlists.size
    }

    /** adds what the file has that the library doesn't; returns (liked songs, playlists) added */
    suspend fun import(file: File): Pair<Int, Int> {
        val json = withContext(Dispatchers.IO) { JSONObject(file.readText()) }
        require(json.optString("kind") == "library") { "it isn't a REPLAY library file" }
        var likedAdded = 0
        val liked = json.optJSONArray("liked") ?: JSONArray()
        for (i in 0 until liked.length()) {
            val song = Song.fromJson(liked.optJSONObject(i)) ?: continue
            if (Library.isLiked(song.id)) continue
            Library.setLiked(song, true); likedAdded++
        }
        var playlistsAdded = 0
        val have = Library.playlists.value.map { it.name.trim().lowercase() }.toSet()
        val lists = json.optJSONArray("playlists") ?: JSONArray()
        for (i in 0 until lists.length()) {
            val p = lists.optJSONObject(i) ?: continue
            val name = p.optString("name").trim().ifEmpty { continue }
            if (name.lowercase() in have) continue
            val arr = p.optJSONArray("songs") ?: JSONArray()
            val songs = (0 until arr.length()).mapNotNull { Song.fromJson(arr.optJSONObject(it)) }
            Library.savePlaylist(null, name, songs); playlistsAdded++
        }
        return likedAdded to playlistsAdded
    }
}

// MigrationReport.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.migration

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File

/**
 * What a Mochy (or REPLAY) export brought over, counted from the imported library itself, and what it couldn't
 * bring. Shown once after the restart that finishes an import, so nobody is told "everything" moved when it didn't.
 */
data class MigrationReport(
    /** "Mochy", "REPLAY" or the raw app id the export came from */
    val fromApp: String,
    val fromVersion: String,
    val librarySongs: Int?,
    val likedSongs: Int?,
    val playlists: Int?,
    val playlistSongs: Int?,
    val savedAlbums: Int?,
    val savedArtists: Int?,
    val plays: Int?,
    /** songs marked downloaded in the library whose files weren't inside the export */
    val downloadsNotIncluded: Int,
    /** local files the library knew about that this phone doesn't have */
    val missingLocalSongs: Int,
) {
    companion object {
        /** counts the staged library before it's swapped in; a count the old schema can't answer stays null rather than guessed */
        fun count(library: File, appId: String, appVersion: String, downloadsIncluded: Boolean, missingLocal: Int): JSONObject {
            val json = JSONObject()
                .put("fromAppId", appId)
                .put("fromVersion", appVersion)
                .put("missingLocal", missingLocal)
            SQLiteDatabase.openDatabase(library.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                fun count(key: String, sql: String) {
                    runCatching { db.rawQuery(sql, null).use { if (it.moveToFirst()) json.put(key, it.getInt(0)) } }
                }
                count("librarySongs", "SELECT COUNT(*) FROM song WHERE inLibrary IS NOT NULL")
                count("likedSongs", "SELECT COUNT(*) FROM song WHERE liked = 1")
                count("playlists", "SELECT COUNT(*) FROM playlist")
                count("playlistSongs", "SELECT COUNT(*) FROM playlist_song_map")
                count("savedAlbums", "SELECT COUNT(*) FROM album WHERE bookmarkedAt IS NOT NULL")
                count("savedArtists", "SELECT COUNT(*) FROM artist WHERE bookmarkedAt IS NOT NULL")
                count("plays", "SELECT COUNT(*) FROM event")
                if (!downloadsIncluded) count("downloadsNotIncluded", "SELECT COUNT(*) FROM song WHERE isDownloaded = 1")
            }
            return json
        }

        /** the report written by the last import, if the restart that applied it just happened; doesn't consume it */
        fun peek(context: Context): MigrationReport? {
            val file = File(context.noBackupFilesDir, NoteName)
            if (!file.exists()) return null
            val note = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
            if (!note.has("fromAppId")) return null
            fun int(key: String): Int? = if (note.has(key)) note.optInt(key) else null
            val appId = note.optString("fromAppId")
            return MigrationReport(
                fromApp = when {
                    appId.startsWith("com.etclabs.replay") || appId.startsWith("com.etclabs.etcmusic") -> "REPLAY"
                    appId.startsWith("com.mochy.") || appId.startsWith("com.mochyy.") -> "Mochy"
                    else -> appId.ifBlank { "another app" }
                },
                fromVersion = note.optString("fromVersion"),
                librarySongs = int("librarySongs"),
                likedSongs = int("likedSongs"),
                playlists = int("playlists"),
                playlistSongs = int("playlistSongs"),
                savedAlbums = int("savedAlbums"),
                savedArtists = int("savedArtists"),
                plays = int("plays"),
                downloadsNotIncluded = note.optInt("downloadsNotIncluded"),
                missingLocalSongs = note.optInt("missingLocal"),
            )
        }

        /** "Mochy", "REPLAY" or the raw app id an export says it came from */
        fun appName(appId: String): String = when {
            appId.startsWith("com.etclabs.replay") || appId.startsWith("com.etclabs.etcmusic") -> "REPLAY"
            appId.startsWith("com.mochy.") || appId.startsWith("com.mochyy.") -> "Mochy"
            else -> appId.ifBlank { "another app" }
        }

        // the note TransferRestore writes when it swaps an import in (TransferRestore.NoteName)
        private const val NoteName = "transfer_restored.json"
    }
}

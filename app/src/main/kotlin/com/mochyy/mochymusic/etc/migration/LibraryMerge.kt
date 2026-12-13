// LibraryMerge.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.migration

import android.content.Context
import android.net.Uri
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.importer.transfer.TransferArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.zip.ZipInputStream

/** what a merge added to the library; every count is rows that weren't there before */
data class MergeResult(
    val songs: Int,
    val likes: Int,
    val albums: Int,
    val artists: Int,
    val playlists: Int,
    val playlistSongs: Int,
    val plays: Int,
    /** the parts that couldn't be brought (a column the export's older library lacks, say), each said once */
    val skipped: List<String>,
)

/**
 * Adds a Mochy (or REPLAY) export's library to the library already on this phone, without replacing anything: songs,
 * artists and albums that aren't here yet, likes and saved albums and artists, playlists and the songs in them, and
 * the listening history. A row that's already here is left exactly as it is (the phone's copy wins), a liked song stays
 * liked, a play is never counted twice (the same song at the same moment is the same play), and a playlist song isn't
 * added twice. It works through the columns both libraries share, so an export from an older Mochy, whose library has
 * fewer columns, merges too. Everything happens in one transaction: if anything fails, nothing changes.
 *
 * Settings aren't merged (the phone's own settings stay); downloaded audio files aren't part of an export's library.
 */
object LibraryMerge {

    suspend fun merge(context: Context, database: MusicDatabase, source: Uri): Result<MergeResult> = withContext(Dispatchers.IO) {
        val work = File(context.cacheDir, "replay-merge").apply { deleteRecursively(); mkdirs() }
        val library = File(work, "library.db")
        try {
            runCatching { extractLibrary(context, source, library) }.getOrElse {
                return@withContext Result.failure(IllegalStateException("Couldn't read the library inside that export.", it))
            }
            if (!library.exists() || library.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("That export has no library inside. Export again from your old app."))
            }
            val db = database.openHelper.writableDatabase
            db.execSQL("ATTACH DATABASE ? AS src", arrayOf(library.path))
            try {
                if (!hasTable(db, "src", "song")) {
                    return@withContext Result.failure(IllegalStateException("The library in that export is damaged. Export again from your old app."))
                }
                val skipped = mutableListOf<String>()
                db.beginTransaction()
                val result = try {
                    val merged = mergeAll(db, skipped)
                    db.setTransactionSuccessful()
                    merged
                } finally {
                    db.endTransaction()
                }
                Result.success(result)
            } finally {
                runCatching { db.execSQL("DETACH DATABASE src") }
            }
        } catch (e: Exception) {
            Timber.w(e, "Library merge failed; nothing was changed")
            Result.failure(e)
        } finally {
            work.deleteRecursively()
        }
    }

    private fun mergeAll(db: SupportSQLiteDatabase, skipped: MutableList<String>): MergeResult {
        fun step(label: String, block: () -> Int): Int = try {
            block()
        } catch (e: Exception) {
            // a part the two libraries can't share is reported, not forced; the rest still comes over
            Timber.w(e, "Merge step skipped: %s", label)
            skipped += label
            0
        }

        // what's here before, so the report says what the merge added, whichever way it got in
        fun count(sql: String): Int = db.query(sql).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val likedBefore = count("SELECT COUNT(*) FROM main.song WHERE liked = 1")
        val savedAlbumsBefore = count("SELECT COUNT(*) FROM main.album WHERE bookmarkedAt IS NOT NULL")
        val savedArtistsBefore = count("SELECT COUNT(*) FROM main.artist WHERE bookmarkedAt IS NOT NULL")

        step("artists") { insertMissing(db, "artist", "id") }
        step("albums") { insertMissing(db, "album", "id") }
        val songs = step("songs") { insertMissing(db, "song", "id") }
        step("song credits") {
            insertMissing(db, "song_artist_map", null, "songId IN (SELECT id FROM main.song) AND artistId IN (SELECT id FROM main.artist)")
        }
        step("song albums") {
            insertMissing(db, "song_album_map", null, "songId IN (SELECT id FROM main.song) AND albumId IN (SELECT id FROM main.album)")
        }
        step("album credits") {
            insertMissing(db, "album_artist_map", null, "albumId IN (SELECT id FROM main.album) AND artistId IN (SELECT id FROM main.artist)")
        }
        // a song liked or saved in the export stays liked or saved here; the phone's own dates are kept when it has them
        step("likes") {
            update(
                db,
                "UPDATE main.song SET liked = 1, likedDate = COALESCE(likedDate, (SELECT s.likedDate FROM src.song s WHERE s.id = main.song.id)) " +
                    "WHERE liked = 0 AND id IN (SELECT id FROM src.song WHERE liked = 1)",
            )
        }
        step("library songs") {
            update(
                db,
                "UPDATE main.song SET inLibrary = (SELECT s.inLibrary FROM src.song s WHERE s.id = main.song.id) " +
                    "WHERE inLibrary IS NULL AND id IN (SELECT id FROM src.song WHERE inLibrary IS NOT NULL)",
            )
        }
        step("saved albums") {
            update(
                db,
                "UPDATE main.album SET bookmarkedAt = (SELECT s.bookmarkedAt FROM src.album s WHERE s.id = main.album.id) " +
                    "WHERE bookmarkedAt IS NULL AND id IN (SELECT id FROM src.album WHERE bookmarkedAt IS NOT NULL)",
            )
        }
        step("saved artists") {
            update(
                db,
                "UPDATE main.artist SET bookmarkedAt = (SELECT s.bookmarkedAt FROM src.artist s WHERE s.id = main.artist.id) " +
                    "WHERE bookmarkedAt IS NULL AND id IN (SELECT id FROM src.artist WHERE bookmarkedAt IS NOT NULL)",
            )
        }
        val playlists = step("playlists") { insertMissing(db, "playlist", "id") }
        // a playlist's songs come in after the ones it already has here, in the export's order, never twice
        val playlistSongs = step("playlist songs") {
            val cols = shared(db, "playlist_song_map").filter { it != "id" && it != "position" }
            val list = cols.joinToString(", ")
            val picked = cols.joinToString(", ") { "s.$it" }
            update(
                db,
                "INSERT INTO main.playlist_song_map ($list, position) " +
                    "SELECT $picked, (SELECT COALESCE(MAX(m.position), -1) FROM main.playlist_song_map m WHERE m.playlistId = s.playlistId) + 1 + s.position " +
                    "FROM src.playlist_song_map s " +
                    "WHERE s.playlistId IN (SELECT id FROM main.playlist) AND s.songId IN (SELECT id FROM main.song) " +
                    "AND NOT EXISTS (SELECT 1 FROM main.playlist_song_map m WHERE m.playlistId = s.playlistId AND m.songId = s.songId) " +
                    "ORDER BY s.playlistId, s.position",
            )
        }
        // plays: the same song at the same moment is the same play, so an export imported twice doesn't double the history
        val plays = step("listening history") {
            val cols = shared(db, "event").filter { it != "id" }
            val list = cols.joinToString(", ")
            val picked = cols.joinToString(", ") { "s.$it" }
            update(
                db,
                "INSERT INTO main.event ($list) SELECT $picked FROM src.event s " +
                    "WHERE s.songId IN (SELECT id FROM main.song) " +
                    "AND NOT EXISTS (SELECT 1 FROM main.event e WHERE e.songId = s.songId AND e.timestamp = s.timestamp)",
            )
        }
        return MergeResult(
            songs = songs,
            likes = count("SELECT COUNT(*) FROM main.song WHERE liked = 1") - likedBefore,
            albums = count("SELECT COUNT(*) FROM main.album WHERE bookmarkedAt IS NOT NULL") - savedAlbumsBefore,
            artists = count("SELECT COUNT(*) FROM main.artist WHERE bookmarkedAt IS NOT NULL") - savedArtistsBefore,
            playlists = playlists,
            playlistSongs = playlistSongs,
            plays = plays,
            skipped = skipped,
        )
    }

    /** INSERT OR IGNORE of the rows not here yet, through the columns both libraries have */
    private fun insertMissing(db: SupportSQLiteDatabase, table: String, key: String?, where: String? = null): Int {
        val cols = shared(db, table)
        if (cols.isEmpty()) return 0
        val list = cols.joinToString(", ")
        val filter = buildList {
            if (key != null) add("$key NOT IN (SELECT $key FROM main.$table)")
            if (where != null) add(where)
        }.joinToString(" AND ").let { if (it.isEmpty()) "" else " WHERE $it" }
        return update(db, "INSERT OR IGNORE INTO main.$table ($list) SELECT $list FROM src.$table$filter")
    }

    private fun update(db: SupportSQLiteDatabase, sql: String): Int {
        db.execSQL(sql)
        return db.query("SELECT changes()").use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /** the columns [table] has in both libraries */
    private fun shared(db: SupportSQLiteDatabase, table: String): List<String> {
        if (!hasTable(db, "src", table)) return emptyList()
        val here = columns(db, "main", table)
        return columns(db, "src", table).filter { it in here }
    }

    private fun columns(db: SupportSQLiteDatabase, schema: String, table: String): List<String> =
        db.query("PRAGMA $schema.table_info($table)").use { c ->
            val name = c.getColumnIndex("name")
            buildList { while (c.moveToNext()) add(c.getString(name)) }
        }

    private fun hasTable(db: SupportSQLiteDatabase, schema: String, table: String): Boolean =
        db.query("SELECT 1 FROM $schema.sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table)).use { it.moveToFirst() }

    // the export's library.db only; nothing else from the zip is unpacked
    private fun extractLibrary(context: Context, source: Uri, target: File) {
        val input = context.contentResolver.openInputStream(source) ?: error("Couldn't open that file")
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == TransferArchive.LibraryEntry) {
                    target.outputStream().use { out -> zip.copyTo(out) }
                    return
                }
            }
        }
    }
}

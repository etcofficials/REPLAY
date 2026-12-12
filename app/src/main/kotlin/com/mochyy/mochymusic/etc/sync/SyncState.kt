// SyncState.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.sync

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** what REPLAY Cloud keeps in step: one kind per cloud table */
enum class SyncKind(val table: String, val keyColumn: String) {
    PLAYLIST("etc_playlists", "playlist_id"),
    FAVORITE("etc_favorites", "song_id"),
    ALBUM("etc_saved_albums", "album_id"),
    ARTIST("etc_saved_artists", "artist_id"),
    PREFS("etc_preferences", "user_id"),
}

/** a change waiting to go up: the newest one per record, so ten edits offline still send once */
data class PendingChange(val kind: SyncKind, val key: String, val delete: Boolean, val payload: String?, val updatedAt: Long)

/**
 * REPLAY Cloud's notes on this phone, in their own small database (etc_sync.db) so Mochy's library schema stays
 * exactly as it is: what each record looked like when it was last in step with the cloud, the outbox of changes
 * still to send (it survives restarts and offline days), and the pull cursors.
 */
class SyncState(context: Context) : SQLiteOpenHelper(context, "etc_sync.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE synced (kind TEXT NOT NULL, key TEXT NOT NULL, hash TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY (kind, key))")
        db.execSQL("CREATE TABLE outbox (kind TEXT NOT NULL, key TEXT NOT NULL, op TEXT NOT NULL, payload TEXT, updated_at INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (kind, key))")
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT)")
        // history: plays brought down from other devices (local event id), and remote event ids already applied
        db.execSQL("CREATE TABLE history_seen (event_id TEXT PRIMARY KEY, local_id INTEGER)")
        db.execSQL("CREATE INDEX history_seen_local ON history_seen (local_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---- last known cloud state

    data class Synced(val hash: String, val updatedAt: Long)

    fun synced(kind: SyncKind): Map<String, Synced> = readableDatabase.rawQuery(
        "SELECT key, hash, updated_at FROM synced WHERE kind = ?", arrayOf(kind.name),
    ).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), Synced(c.getString(1), c.getLong(2))) } }

    fun markSynced(kind: SyncKind, key: String, hash: String, updatedAt: Long) {
        writableDatabase.insertWithOnConflict(
            "synced", null,
            ContentValues().apply { put("kind", kind.name); put("key", key); put("hash", hash); put("updated_at", updatedAt) },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun forgetSynced(kind: SyncKind, key: String) {
        writableDatabase.delete("synced", "kind = ? AND key = ?", arrayOf(kind.name, key))
    }

    // ---- outbox

    fun enqueue(change: PendingChange) {
        writableDatabase.insertWithOnConflict(
            "outbox", null,
            ContentValues().apply {
                put("kind", change.kind.name); put("key", change.key); put("op", if (change.delete) "delete" else "upsert")
                put("payload", change.payload); put("updated_at", change.updatedAt); put("attempts", 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun pending(kind: SyncKind? = null): List<PendingChange> = readableDatabase.rawQuery(
        if (kind == null) "SELECT kind, key, op, payload, updated_at FROM outbox ORDER BY updated_at"
        else "SELECT kind, key, op, payload, updated_at FROM outbox WHERE kind = ? ORDER BY updated_at",
        if (kind == null) null else arrayOf(kind.name),
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                val k = runCatching { SyncKind.valueOf(c.getString(0)) }.getOrNull() ?: continue
                add(PendingChange(k, c.getString(1), c.getString(2) == "delete", c.getString(3), c.getLong(4)))
            }
        }
    }

    fun pendingCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM outbox", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun done(change: PendingChange) {
        // only if nothing newer replaced it while it was on its way
        writableDatabase.delete("outbox", "kind = ? AND key = ? AND updated_at = ?", arrayOf(change.kind.name, change.key, change.updatedAt.toString()))
    }

    fun drop(kind: SyncKind, key: String) {
        writableDatabase.delete("outbox", "kind = ? AND key = ?", arrayOf(kind.name, key))
    }

    fun failed(change: PendingChange) {
        writableDatabase.execSQL("UPDATE outbox SET attempts = attempts + 1 WHERE kind = ? AND key = ?", arrayOf(change.kind.name, change.key))
    }

    // ---- history

    fun historySeen(eventId: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM history_seen WHERE event_id = ?", arrayOf(eventId)).use { it.moveToFirst() }

    fun markHistorySeen(eventId: String, localId: Long?) {
        writableDatabase.insertWithOnConflict(
            "history_seen", null,
            ContentValues().apply { put("event_id", eventId); if (localId != null) put("local_id", localId) else putNull("local_id") },
            SQLiteDatabase.CONFLICT_IGNORE,
        )
    }

    /** local event ids that came from another device, so they're never sent back up as this phone's plays */
    fun fromOtherDevices(localIds: Collection<Long>): Set<Long> {
        if (localIds.isEmpty()) return emptySet()
        val out = HashSet<Long>()
        localIds.chunked(500).forEach { chunk ->
            readableDatabase.rawQuery(
                "SELECT local_id FROM history_seen WHERE local_id IN (${chunk.joinToString(",") { "?" }})",
                chunk.map { it.toString() }.toTypedArray(),
            ).use { c -> while (c.moveToNext()) out += c.getLong(0) }
        }
        return out
    }

    // ---- meta

    fun meta(key: String): String? =
        readableDatabase.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun setMeta(key: String, value: String?) {
        if (value == null) writableDatabase.delete("meta", "key = ?", arrayOf(key))
        else writableDatabase.insertWithOnConflict("meta", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** forgets everything about the account this phone was linked to (disconnecting, or a different account signing in) */
    fun reset() {
        writableDatabase.apply {
            beginTransaction()
            try {
                delete("synced", null, null)
                delete("outbox", null, null)
                delete("meta", null, null)
                delete("history_seen", null, null)
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
    }
}

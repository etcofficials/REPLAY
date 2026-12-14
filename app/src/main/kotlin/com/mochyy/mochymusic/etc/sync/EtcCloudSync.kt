// EtcCloudSync.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.sync

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.account.EtcAccount
import com.mochyy.mochymusic.etc.cloud.Supabase
import com.mochyy.mochymusic.importer.transfer.TransferArchive
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** how the last sync went, for the account page */
sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    data class Done(val atMs: Long, val sent: Int, val received: Int) : SyncStatus
    /** a big share of the library vanished from this phone at once; nothing is deleted from the cloud until the user says so */
    data class Guarded(val kind: SyncKind, val missing: Int) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

/** what the cloud holds for the account, for the first sign-in on a phone */
data class CloudSummary(val playlists: Int, val favorites: Int, val albums: Int, val artists: Int, val plays: Int, val devices: Int, val hasPreferences: Boolean) {
    val isEmpty: Boolean get() = playlists + favorites + albums + artists + plays == 0 && !hasPreferences
}

/**
 * REPLAY Cloud: keeps the signed-in user's playlists, liked songs, saved albums and artists, listening history and
 * settings in step across their devices, through their own rows in Supabase.
 *
 * Each run: (1) compare the library with what was last in step and queue only what changed, (2) pull what other
 * devices changed since the last pull, (3) send the queue. Offline, step 1 still runs and the queue waits; the
 * worker runs again once there's a network. Conflicts: the newer edit wins; a playlist edited on this phone that
 * loses keeps a copy here so no edit disappears. Deletes are tombstones in the cloud (restorable for 30 days), and
 * when a big share of something disappears at once the deletes are held back until the user confirms.
 */
@Singleton
class EtcCloudSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val account: EtcAccount,
    private val database: MusicDatabase,
) {
    private val state by lazy { SyncState(context) }
    private val library by lazy { LocalLibrary(database) }
    private val prefs by lazy { context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE) }
    private val runLock = Mutex()

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    /** sync is on for the account this phone is linked to */
    val isEnabled: Boolean get() = prefs.getBoolean(EnabledKey, false) && account.session.value?.userId == prefs.getString(LinkedUserKey, null)

    val lastSyncMs: Long get() = prefs.getLong(LastSyncKey, 0L)

    private val deviceId: String
        get() = prefs.getString(DeviceIdKey, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(DeviceIdKey, it).apply() }

    // ---- turning it on and off

    suspend fun cloudSummary(): CloudSummary {
        val token = account.validToken() ?: throw IOException("Not signed in")
        val reply = Supabase.call("POST", "/rest/v1/rpc/etc_cloud_summary", token, "{}")
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        val j = JSONObject(reply.body)
        return CloudSummary(j.optInt("playlists"), j.optInt("favorites"), j.optInt("albums"), j.optInt("artists"), j.optInt("plays"), j.optInt("devices"), j.optBoolean("has_preferences"))
    }

    /**
     * Links this phone to the signed-in account and turns sync on. A different account than last time starts from a
     * clean slate, so nothing from one account ever lands in another. The first run merges: it adds what the cloud
     * has, sends what this phone has, and deletes nothing.
     */
    suspend fun enable() {
        val userId = account.session.value?.userId ?: throw IOException("Not signed in")
        if (prefs.getString(LinkedUserKey, null) != userId) state.reset()
        prefs.edit().putString(LinkedUserKey, userId).putBoolean(EnabledKey, true).apply()
        runCatching { setProfileSync(true) }
        EtcCloudSyncWorker.schedule(context)
    }

    /** stops syncing; what's in the cloud stays, and the queue is kept in case it's turned on again */
    suspend fun disable() {
        prefs.edit().putBoolean(EnabledKey, false).apply()
        runCatching { setProfileSync(false) }
        EtcCloudSyncWorker.cancel(context)
    }

    /** forgets the link between this phone and the account (sign out of REPLAY Account, or disconnect) */
    fun unlink() {
        prefs.edit().remove(EnabledKey).remove(LinkedUserKey).remove(LastSyncKey).apply()
        state.reset()
        EtcCloudSyncWorker.cancel(context)
        _status.value = SyncStatus.Idle
        _pending.value = 0
    }

    /** deletes everything in REPLAY Cloud for this account (the account itself stays) and turns sync off */
    suspend fun deleteCloudData() {
        val token = account.validToken() ?: throw IOException("Not signed in")
        val reply = Supabase.call("POST", "/rest/v1/rpc/etc_delete_my_cloud_data", token, "{}")
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        prefs.edit().putBoolean(EnabledKey, false).remove(LastSyncKey).apply()
        state.reset()
        EtcCloudSyncWorker.cancel(context)
        _status.value = SyncStatus.Idle
    }

    private suspend fun setProfileSync(on: Boolean) {
        val token = account.validToken() ?: return
        val userId = account.session.value?.userId ?: return
        Supabase.call(
            "PATCH", "/rest/v1/etc_profiles?user_id=eq.$userId", token,
            JSONObject().put("cloud_sync_enabled", on).put("updated_at", Instant.now().toString()).toString(),
            mapOf("Prefer" to "return=minimal"),
        )
    }

    // ---- the guard

    /** the user said the missing items really are gone: send those deletes */
    suspend fun confirmGuardedDeletes() {
        state.setMeta(GuardOverrideKey, "1")
        sync()
    }

    /** the user wants the missing items back: forget they were in step, so the next pull puts them back */
    suspend fun restoreGuarded(kind: SyncKind) {
        state.synced(kind).keys.forEach { state.forgetSynced(kind, it) }
        state.setMeta(cursorKey(kind), null)
        sync()
    }

    // ---- settings

    /** puts the settings saved in REPLAY Cloud onto this phone (sign-ins and keys are never in there) */
    suspend fun restoreSettings(): Boolean {
        val token = account.validToken() ?: return false
        val userId = account.session.value?.userId ?: return false
        val reply = Supabase.call("GET", "/rest/v1/etc_preferences?select=prefs&user_id=eq.$userId", token)
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        val prefsJson = JSONArray(reply.body).optJSONObject(0)?.optJSONObject("prefs") ?: return false
        context.dataStore.edit { TransferArchive.jsonIntoPreferences(prefsJson, it) }
        return true
    }

    // ---- a run

    // library reads and network calls never run on the main thread, whoever calls this
    suspend fun sync(): SyncStatus = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runLocked() }

    private suspend fun runLocked(): SyncStatus = runLock.withLock {
        if (!Supabase.isConfigured || !isEnabled) return SyncStatus.Idle.also { _status.value = it }
        // REPLAY account spaces: never sync one account's cloud into another's library (while a switch is pending)
        if (!com.mochyy.mochymusic.etc.account.AccountSpaces.libraryIsFor(account.session.value?.userId)) {
            return SyncStatus.Idle.also { _status.value = it }
        }
        _status.value = SyncStatus.Running
        val outcome = try {
            val token = account.validToken() ?: return SyncStatus.Failed("Signed out").also { _status.value = it }
            val guard = detectChanges()
            val received = pull(token)
            val sent = push(token)
            val historySent = pushHistory(token)
            registerDevice(token)
            prefs.edit().putLong(LastSyncKey, System.currentTimeMillis()).apply()
            guard ?: SyncStatus.Done(System.currentTimeMillis(), sent + historySent, received)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(Tag).w(e, "REPLAY Cloud sync failed")
            SyncStatus.Failed(if (e is IOException) "Couldn't reach REPLAY Cloud. It'll try again when you're online." else "Sync stopped: ${e.message}")
        }
        _pending.value = state.pendingCount()
        _status.value = outcome
        outcome
    }

    /** step 1: what changed on this phone since it was last in step, into the outbox; works offline */
    suspend fun detectChanges(): SyncStatus.Guarded? {
        var guarded: SyncStatus.Guarded? = null
        val now = System.currentTimeMillis()
        val override = state.meta(GuardOverrideKey) == "1"
        for ((kind, records) in listOf(
            SyncKind.PLAYLIST to library.playlists(),
            SyncKind.FAVORITE to library.favorites(),
            SyncKind.ALBUM to library.savedAlbums(),
            SyncKind.ARTIST to library.savedArtists(),
        )) {
            val synced = state.synced(kind)
            val local = records.associateBy { it.key }
            for (record in records) {
                val before = synced[record.key]
                if (before?.hash == record.hash) continue
                // never in step before (first sync, or new): the item's own time, so on a first merge a newer edit made on
                // another device still wins; after that, the item's own time when it's newer than the last sync, else when the change was seen
                val at = if (before == null) (record.entityTime ?: 0L).coerceAtMost(now)
                else record.entityTime?.takeIf { it > before.updatedAt }?.coerceAtMost(now) ?: now
                state.enqueue(PendingChange(kind, record.key, delete = false, payload = record.payload.toString(), updatedAt = at))
            }
            val missing = synced.keys.filter { it !in local }
            val tooMany = missing.size >= GuardMinimum && missing.size * 2 >= synced.size
            if (tooMany && !override) {
                guarded = SyncStatus.Guarded(kind, missing.size)
                continue
            }
            missing.forEach { key -> state.enqueue(PendingChange(kind, key, delete = true, payload = null, updatedAt = now)) }
        }
        if (override) state.setMeta(GuardOverrideKey, null)
        settingsChange(now)?.let(state::enqueue)
        _pending.value = state.pendingCount()
        return guarded
    }

    private suspend fun settingsChange(now: Long): PendingChange? {
        val snapshot = TransferArchive.preferencesToJson(context.dataStore.data.first(), TransferArchive.LoginKeys + DeviceOnlyKeys)
        val hash = sha256(snapshot.toString())
        if (state.synced(SyncKind.PREFS)["prefs"]?.hash == hash) return null
        return PendingChange(SyncKind.PREFS, "prefs", delete = false, payload = snapshot.toString(), updatedAt = now)
    }

    /** step 2: what changed in the cloud since the last pull, applied here unless this phone holds a newer edit */
    private suspend fun pull(token: String): Int {
        var received = 0
        for (kind in listOf(SyncKind.ARTIST, SyncKind.ALBUM, SyncKind.FAVORITE, SyncKind.PLAYLIST)) {
            // a few minutes of overlap, since a write that started earlier can land after a later one; applying twice is harmless
            val cursor = state.meta(cursorKey(kind))?.toLongOrNull()?.minus(PullOverlapMs)?.coerceAtLeast(0L) ?: 0L
            var offset = 0
            var newest = state.meta(cursorKey(kind))?.toLongOrNull() ?: 0L
            while (true) {
                val rows = fetch(token, kind, cursor, offset)
                if (rows.length() == 0) break
                val pendingByKey = state.pending(kind).associateBy { it.key }
                val tracks = if (kind == SyncKind.PLAYLIST) playlistTracks(token, rows) else emptyMap()
                val applied = mutableListOf<String>()
                library.write {
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        val key = row.getString(kind.keyColumn)
                        val remoteAt = millis(row.optString("updated_at"))
                        val deleted = !row.isNull("deleted_at")
                        newest = maxOf(newest, millis(row.optString("server_updated_at")))
                        val mine = pendingByKey[key]
                        if (mine != null && mine.updatedAt >= remoteAt) continue // this phone's edit is newer and goes up next
                        if (mine != null) {
                            // the cloud's edit is newer: it wins, but a playlist edited here is kept as a copy
                            if (kind == SyncKind.PLAYLIST && !mine.delete && mine.payload != null && !deleted &&
                                !sameSongs(JSONObject(mine.payload), row, tracks[key])
                            ) keepCopy(key, JSONObject(mine.payload))
                            state.drop(kind, key)
                        }
                        apply(kind, key, row, deleted, tracks[key])
                        applied += key
                        received++
                    }
                }
                // what this phone looks like now for those records is what's in step
                markApplied(kind, applied)
                if (rows.length() < PageSize) break
                offset += rows.length()
            }
            state.setMeta(cursorKey(kind), newest.toString())
        }
        received += pullHistory(token)
        return received
    }

    private fun LocalLibrary.Writer.apply(kind: SyncKind, key: String, row: JSONObject, deleted: Boolean, tracks: JSONArray?) {
        when (kind) {
            SyncKind.FAVORITE -> if (deleted) setUnliked(key) else setLiked(key, millisOrNull(row.optString("liked_at")), row.optJSONObject("song")?.put("id", key))
            SyncKind.ALBUM -> if (deleted) setAlbumUnsaved(key) else setAlbumSaved(key, millisOrNull(row.optString("saved_at")), row.optJSONObject("album"))
            SyncKind.ARTIST -> if (deleted) setArtistUnsaved(key) else setArtistSaved(key, millisOrNull(row.optString("saved_at")), row.optJSONObject("artist"))
            SyncKind.PLAYLIST -> {
                if (deleted) {
                    deletePlaylist(key)
                    return
                }
                val payload = JSONObject()
                    .put("name", row.optString("name")).put("description", row.opt("description")).put("thumbnail_url", row.opt("thumbnail_url"))
                    .put("browse_id", row.opt("browse_id")).put("is_editable", row.optBoolean("is_editable", true))
                    .put("bookmarked_at", millisOrNull(row.optString("bookmarked_at")) ?: JSONObject.NULL)
                    .put("created_at", millisOrNull(row.optString("created_at")) ?: JSONObject.NULL)
                    .put("tracks", tracks ?: JSONArray())
                // the same playlist made separately on this phone isn't added a second time
                val twin = library.sameLocalPlaylist(payload)
                if (twin != null && twin != key) return
                putPlaylist(key, payload)
            }
            SyncKind.PREFS -> Unit
        }
    }

    // same name and the same songs in the same order: nothing of this phone's would be lost, so no copy is needed
    private fun sameSongs(local: JSONObject, row: JSONObject, remoteTracks: JSONArray?): Boolean {
        fun ids(tracks: JSONArray?) = tracks?.let { t -> (0 until t.length()).mapNotNull { t.optJSONObject(it)?.optString("song_id") } }.orEmpty()
        return local.optString("name") == row.optString("name") && ids(local.optJSONArray("tracks")) == ids(remoteTracks)
    }

    private fun LocalLibrary.Writer.keepCopy(originalId: String, payload: JSONObject) {
        val copyId = com.mochyy.mochymusic.db.entities.PlaylistEntity.generatePlaylistId()
        putPlaylist(copyId, payload.put("name", "${payload.optString("name")} (this phone's version)"))
        Timber.tag(Tag).i("kept this phone's edit of %s as %s", originalId, copyId)
    }

    private fun markApplied(kind: SyncKind, keys: List<String>) {
        if (keys.isEmpty()) return
        val now = when (kind) {
            SyncKind.PLAYLIST -> library.playlists()
            SyncKind.FAVORITE -> library.favorites()
            SyncKind.ALBUM -> library.savedAlbums()
            SyncKind.ARTIST -> library.savedArtists()
            SyncKind.PREFS -> emptyList()
        }.associateBy { it.key }
        val stamp = System.currentTimeMillis()
        keys.forEach { key ->
            val record = now[key]
            if (record != null) state.markSynced(kind, key, record.hash, stamp) else state.forgetSynced(kind, key)
        }
    }

    private suspend fun fetch(token: String, kind: SyncKind, cursor: Long, offset: Int): JSONArray {
        val since = Uri.encode(Instant.ofEpochMilli(cursor).toString())
        val reply = Supabase.call(
            "GET",
            "/rest/v1/${kind.table}?select=*&server_updated_at=gt.$since&order=server_updated_at.asc&limit=$PageSize&offset=$offset",
            token,
        )
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        return JSONArray(reply.body)
    }

    private suspend fun playlistTracks(token: String, rows: JSONArray): Map<String, JSONArray> {
        val ids = (0 until rows.length()).map { rows.getJSONObject(it) }.filter { it.isNull("deleted_at") }.map { it.getString("playlist_id") }
        if (ids.isEmpty()) return emptyMap()
        val out = HashMap<String, JSONArray>()
        ids.chunked(50).forEach { chunk ->
            val list = Uri.encode(chunk.joinToString(",") { "\"${it.replace("\"", "")}\"" })
            var offset = 0
            while (true) {
                val reply = Supabase.call(
                    "GET", "/rest/v1/etc_playlist_tracks?select=playlist_id,position,song_id,set_video_id,song&playlist_id=in.($list)&order=playlist_id.asc,position.asc&limit=1000&offset=$offset", token,
                )
                if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
                val page = JSONArray(reply.body)
                for (i in 0 until page.length()) {
                    val t = page.getJSONObject(i)
                    out.getOrPut(t.getString("playlist_id")) { JSONArray() }
                        .put(JSONObject().put("song_id", t.getString("song_id")).put("set_video_id", t.opt("set_video_id")).put("song", t.optJSONObject("song")))
                }
                if (page.length() < 1000) break
                offset += page.length()
            }
        }
        return out
    }

    /** step 3: the outbox, oldest first; a change the cloud already has a newer edit of is dropped and pulled next time */
    private suspend fun push(token: String): Int {
        val userId = account.session.value?.userId ?: return 0
        var sent = 0
        val local = mapOf(
            SyncKind.PLAYLIST to lazy { library.playlists().associateBy { it.key } },
            SyncKind.FAVORITE to lazy { library.favorites().associateBy { it.key } },
            SyncKind.ALBUM to lazy { library.savedAlbums().associateBy { it.key } },
            SyncKind.ARTIST to lazy { library.savedArtists().associateBy { it.key } },
        )
        for (change in state.pending()) {
            try {
                val iso = Instant.ofEpochMilli(change.updatedAt).toString()
                val reply = when (change.kind) {
                    SyncKind.PLAYLIST -> {
                        val payload = change.payload?.let(::JSONObject) ?: JSONObject()
                        val p = JSONObject()
                            .put("playlist_id", change.key).put("name", payload.optString("name").ifBlank { "Playlist" })
                            .put("description", payload.opt("description")).put("thumbnail_url", payload.opt("thumbnail_url"))
                            .put("browse_id", payload.opt("browse_id")).put("is_editable", payload.optBoolean("is_editable", true))
                            .put("bookmarked_at", payload.longOrNull("bookmarked_at")?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                            .put("created_at", payload.longOrNull("created_at")?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                            .put("updated_at", iso).put("deleted_at", if (change.delete) iso else JSONObject.NULL).put("origin_device", deviceId)
                        if (change.delete) p.put("name", state.meta("name:${change.key}") ?: "Deleted playlist")
                        val tracks = if (change.delete) JSONArray() else payload.optJSONArray("tracks") ?: JSONArray()
                        Supabase.call("POST", "/rest/v1/rpc/etc_put_playlist", token, JSONObject().put("p", p).put("tracks", tracks).toString())
                    }
                    SyncKind.PREFS -> Supabase.call(
                        "POST", "/rest/v1/etc_preferences?on_conflict=user_id", token,
                        JSONArray().put(
                            JSONObject().put("user_id", userId).put("prefs", JSONObject(change.payload ?: "{}")).put("updated_at", iso).put("updated_by_device", deviceId),
                        ).toString(),
                        mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
                    )
                    else -> {
                        val payload = change.payload?.let(::JSONObject) ?: JSONObject()
                        val row = JSONObject().put("user_id", userId).put(change.kind.keyColumn, change.key)
                            .put("updated_at", iso).put("deleted_at", if (change.delete) iso else JSONObject.NULL)
                        when (change.kind) {
                            SyncKind.FAVORITE -> row.put("song", payload.optJSONObject("song") ?: JSONObject())
                                .put("liked_at", payload.longOrNull("liked_at")?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                            SyncKind.ALBUM -> row.put("album", payload.optJSONObject("album") ?: JSONObject())
                                .put("saved_at", payload.longOrNull("saved_at")?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                            SyncKind.ARTIST -> row.put("artist", payload.optJSONObject("artist") ?: JSONObject())
                                .put("saved_at", payload.longOrNull("saved_at")?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                            else -> Unit
                        }
                        // a delete keeps the last known details out of the tombstone: the row's other columns stay as they were
                        if (change.delete) { row.remove("song"); row.remove("album"); row.remove("artist"); row.remove("liked_at"); row.remove("saved_at") }
                        Supabase.call(
                            "POST", "/rest/v1/${change.kind.table}?on_conflict=user_id,${change.kind.keyColumn}", token,
                            JSONArray().put(row).toString(),
                            mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
                        )
                    }
                }
                if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
                state.done(change)
                // remember what's now in step, from this phone's current copy
                when {
                    change.kind == SyncKind.PREFS -> state.markSynced(SyncKind.PREFS, "prefs", sha256(change.payload ?: ""), change.updatedAt)
                    change.delete -> state.forgetSynced(change.kind, change.key)
                    else -> local[change.kind]?.value?.get(change.key)?.let {
                        state.markSynced(change.kind, change.key, it.hash, change.updatedAt)
                        if (change.kind == SyncKind.PLAYLIST) state.setMeta("name:${change.key}", it.payload.optString("name"))
                    }
                }
                sent++
            } catch (e: Supabase.HttpException) {
                // a bad row shouldn't hold up the rest; it's retried next run and given up on after a few tries
                state.failed(change)
                if (e.code == 401 || e.code >= 500) throw e
                Timber.tag(Tag).w(e, "REPLAY Cloud turned down %s %s", change.kind, change.key)
            }
        }
        return sent
    }

    private suspend fun pushHistory(token: String): Int {
        val userId = account.session.value?.userId ?: return 0
        var after = state.meta(HistoryPushedKey)?.toLongOrNull() ?: -1L
        // the whole history goes up, 500 plays a request, its place saved after each, so the account's total
        // listening time is complete; a run cut short carries on from where it stopped
        if (after < 0) after = 0
        var sent = 0
        while (true) {
            val plays = library.playsAfter(after, HistoryBatch)
            if (plays.isEmpty()) break
            val fromElsewhere = state.fromOtherDevices(plays.map { it.localId })
            val rows = JSONArray()
            plays.filter { it.localId !in fromElsewhere }.forEach { play ->
                rows.put(
                    JSONObject().put("user_id", userId).put("event_id", "$deviceId:${play.localId}").put("song_id", play.song.getString("id"))
                        .put("song", play.song).put("played_at", Instant.ofEpochMilli(play.playedAt).toString()).put("play_ms", play.playMs.coerceAtLeast(0))
                        .put("device_id", deviceId),
                )
            }
            if (rows.length() > 0) {
                val reply = Supabase.call(
                    "POST", "/rest/v1/etc_listening_history?on_conflict=user_id,event_id", token, rows.toString(),
                    mapOf("Prefer" to "resolution=ignore-duplicates,return=minimal"),
                )
                if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
                sent += rows.length()
            }
            after = plays.last().localId
            state.setMeta(HistoryPushedKey, after.toString())
            if (plays.size < HistoryBatch) break
        }
        return sent
    }

    private suspend fun pullHistory(token: String): Int {
        val cursor = state.meta(HistoryPulledKey)?.toLongOrNull()?.minus(PullOverlapMs)?.coerceAtLeast(0L) ?: 0L
        var newest = state.meta(HistoryPulledKey)?.toLongOrNull() ?: 0L
        var offset = 0
        var received = 0
        val me = Uri.encode(deviceId)
        while (true) {
            val since = Uri.encode(Instant.ofEpochMilli(cursor).toString())
            val reply = Supabase.call(
                "GET", "/rest/v1/etc_listening_history?select=*&device_id=neq.$me&server_updated_at=gt.$since&order=server_updated_at.asc&limit=$PageSize&offset=$offset", token,
            )
            if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
            val rows = JSONArray(reply.body)
            if (rows.length() == 0) break
            val fresh = (0 until rows.length()).map { rows.getJSONObject(it) }.filter { !state.historySeen(it.getString("event_id")) }
            val added = mutableListOf<Pair<String, Long>>()
            library.write {
                fresh.forEach { row ->
                    val song = row.optJSONObject("song")?.put("id", row.getString("song_id")) ?: return@forEach
                    added += row.getString("event_id") to addPlay(song, millis(row.getString("played_at")), row.optLong("play_ms"))
                }
            }
            added.forEach { (eventId, localId) -> state.markHistorySeen(eventId, localId) }
            received += added.size
            (0 until rows.length()).forEach { newest = maxOf(newest, millis(rows.getJSONObject(it).optString("server_updated_at"))) }
            if (rows.length() < PageSize) break
            offset += rows.length()
        }
        state.setMeta(HistoryPulledKey, newest.toString())
        return received
    }

    private suspend fun registerDevice(token: String) {
        val userId = account.session.value?.userId ?: return
        runCatching {
            Supabase.call(
                "POST", "/rest/v1/etc_devices?on_conflict=user_id,device_id", token,
                JSONArray().put(
                    JSONObject().put("user_id", userId).put("device_id", deviceId).put("name", "${Build.MANUFACTURER} ${Build.MODEL}".take(120))
                        .put("app_version", BuildConfig.VERSION_NAME).put("last_sync_at", Instant.now().toString()),
                ).toString(),
                mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
            )
        }
    }

    private fun millis(iso: String): Long = millisOrNull(iso) ?: 0L

    private fun millisOrNull(iso: String?): Long? =
        iso?.takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

    private fun cursorKey(kind: SyncKind) = "cursor:${kind.name}"

    companion object {
        private const val Tag = "EtcCloudSync"
        private const val PrefsName = "etc_cloud"
        private const val EnabledKey = "enabled"
        private const val LinkedUserKey = "linked_user"
        private const val LastSyncKey = "last_sync"
        private const val DeviceIdKey = "device_id"
        private const val GuardOverrideKey = "guard_override"
        private const val HistoryPushedKey = "history_pushed"
        private const val HistoryPulledKey = "history_pulled"
        private const val PageSize = 500
        private const val HistoryBatch = 500
        private const val PullOverlapMs = 5 * 60_000L

        /** at least this many items gone at once, and half or more of what was in step, holds the deletes back */
        private const val GuardMinimum = 10

        // settings that only make sense on the phone they were set on stay out of the cloud copy
        private val DeviceOnlyKeys = setOf<String>()

        /** quick check for App start and the worker: is REPLAY Cloud switched on at all, without building the whole graph */
        fun enabledOnThisPhone(context: Context): Boolean =
            context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE).getBoolean(EnabledKey, false)
    }
}

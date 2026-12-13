// BlendRepository.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.blend

import android.content.Context
import androidx.compose.runtime.Immutable
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.account.EtcAccount
import com.mochyy.mochymusic.etc.cloud.Supabase
import com.mochyy.mochymusic.etc.intel.ReplayIntelligence
import com.mochyy.mochymusic.utils.NotRecommended
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class Blend(
    val id: String,
    val name: String,
    val createdAt: String,
    val updatedAt: String,
    val generatedAt: String?,
    val compatibility: BlendCompatibility?,
)

@Immutable
data class BlendCompatibility(
    val score: Int,
    val artistOverlap: Int,
    val songOverlap: Int,
    val commonArtists: List<String>,
    val sharedSongs: Int,
    val tracks: Int,
    val basis: String,
)

@Immutable
data class BlendMember(val userId: String, val username: String, val avatarUrl: String?, val role: String, val joinedAt: String)

/** one song of the shared playlist; [song] is the cloud's song JSON, the same on Android and Windows */
@Immutable
data class BlendTrack(val position: Int, val songId: String, val song: JSONObject, val reason: String, val via: List<String>) {
    val title: String get() = song.optString("title")
    val artist: String get() = song.optJSONArray("artists")?.let { a -> (0 until a.length()).joinToString(", ") { a.optJSONObject(it)?.optString("name").orEmpty() } }.orEmpty()
    val thumbnail: String? get() = song.optString("thumbnail_url").takeIf { it.isNotBlank() && it != "null" }
}

@Immutable
data class BlendActivity(val at: String, val kind: String, val actor: String?, val detail: String?)

@Immutable
data class BlendInvitation(val id: String, val blendName: String, val inviter: String?, val createdAt: String)

@Immutable
data class BlendPreview(val valid: Boolean, val blendId: String?, val name: String?, val alreadyMember: Boolean, val members: List<String>)

class BlendException(val code: String, message: String) : Exception(message)

/**
 * REPLAY Blend on Android, against the backend Android and Windows share (supabase/migrations/2026121600*_etc_blend*).
 * Every change goes through a server function that checks membership; this phone only ever uploads its own taste
 * summary, and only for Blends it has joined.
 */
@Singleton
class BlendRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val account: EtcAccount,
    private val database: MusicDatabase,
    private val intelligence: ReplayIntelligence,
) {
    private val prefs by lazy { context.getSharedPreferences("etc_blend", Context.MODE_PRIVATE) }

    val available: Boolean get() = Supabase.isConfigured
    val signedIn: Boolean get() = account.session.value != null
    val myUserId: String? get() = account.session.value?.userId

    private suspend fun token(): String = account.validToken() ?: throw BlendException("not_signed_in", "Sign in to your ETC Account to use Blend")

    private suspend fun rpc(name: String, body: JSONObject): String {
        val reply = Supabase.call("POST", "/rest/v1/rpc/$name", token(), body.toString())
        if (!reply.ok) throw errorOf(reply)
        return reply.body
    }

    private suspend fun get(path: String): JSONArray {
        val reply = Supabase.call("GET", path, token())
        if (!reply.ok) throw errorOf(reply)
        return JSONArray(reply.body)
    }

    private fun errorOf(reply: Supabase.Reply): BlendException {
        val message = runCatching { JSONObject(reply.body).optString("message") }.getOrNull().orEmpty()
        return BlendException(message.ifBlank { "http_${reply.code}" }, message.ifBlank { "REPLAY Cloud answered ${reply.code}" })
    }

    // ---- reading

    suspend fun blends(): List<Blend> = withContext(Dispatchers.IO) {
        val rows = get("/rest/v1/etc_blends?select=id,name,created_at,updated_at,generated_at,compatibility&order=updated_at.desc")
        (0 until rows.length()).map { blendOf(rows.getJSONObject(it)) }
    }

    suspend fun blend(id: String): Blend? = withContext(Dispatchers.IO) {
        val rows = get("/rest/v1/etc_blends?select=id,name,created_at,updated_at,generated_at,compatibility&id=eq.$id")
        if (rows.length() == 0) null else blendOf(rows.getJSONObject(0))
    }

    suspend fun members(id: String): List<BlendMember> = withContext(Dispatchers.IO) {
        val rows = get("/rest/v1/etc_blend_members?select=user_id,username,avatar_url,role,joined_at&blend_id=eq.$id&order=joined_at.asc")
        (0 until rows.length()).map { rows.getJSONObject(it) }.map {
            BlendMember(it.getString("user_id"), it.optString("username").ifBlank { "REPLAY listener" }, it.optString("avatar_url").takeIf { u -> u.isNotBlank() && u != "null" }, it.optString("role"), it.optString("joined_at"))
        }
    }

    suspend fun tracks(id: String): List<BlendTrack> = withContext(Dispatchers.IO) {
        val rows = get("/rest/v1/etc_blend_tracks?select=position,song_id,song,reason,via&blend_id=eq.$id&order=position.asc")
        (0 until rows.length()).map { rows.getJSONObject(it) }.map { r ->
            val via = r.optJSONArray("via")
            BlendTrack(r.getInt("position"), r.getString("song_id"), r.optJSONObject("song") ?: JSONObject(), r.optString("reason"), (0 until (via?.length() ?: 0)).map { via!!.getString(it) })
        }
    }

    suspend fun activity(id: String): List<BlendActivity> = withContext(Dispatchers.IO) {
        val rows = get("/rest/v1/etc_blend_activity?select=at,kind,actor,detail&blend_id=eq.$id&order=at.desc&limit=40")
        (0 until rows.length()).map { rows.getJSONObject(it) }.map {
            BlendActivity(it.optString("at"), it.optString("kind"), it.optString("actor").takeIf { a -> a.isNotBlank() && a != "null" }, it.optString("detail").takeIf { d -> d.isNotBlank() && d != "null" })
        }
    }

    suspend fun invitations(): List<BlendInvitation> = withContext(Dispatchers.IO) {
        val me = myUserId ?: return@withContext emptyList()
        val rows = get("/rest/v1/etc_blend_invitations?select=id,blend_name,inviter_username,created_at&invitee=eq.$me&status=eq.pending&order=created_at.desc")
        (0 until rows.length()).map { rows.getJSONObject(it) }.map {
            BlendInvitation(it.getString("id"), it.optString("blend_name"), it.optString("inviter_username").takeIf { i -> i.isNotBlank() && i != "null" }, it.optString("created_at"))
        }
    }

    suspend fun preview(code: String): BlendPreview = withContext(Dispatchers.IO) {
        val j = JSONObject(rpc("etc_blend_preview", JSONObject().put("p_code", code.trim())))
        val members = j.optJSONArray("members")
        BlendPreview(
            valid = j.optBoolean("valid"),
            blendId = j.optString("blend_id").takeIf { it.isNotBlank() },
            name = j.optString("name").takeIf { it.isNotBlank() },
            alreadyMember = j.optBoolean("already_member"),
            members = (0 until (members?.length() ?: 0)).map { members!!.getJSONObject(it).optString("username") },
        )
    }

    // ---- changing

    suspend fun create(name: String): String = withContext(Dispatchers.IO) {
        val id = JSONObject("{\"v\":${rpc("etc_blend_create", JSONObject().put("p_name", name))}}").getString("v")
        shareTaste(id, force = true)
        id
    }

    suspend fun newCode(id: String): String = withContext(Dispatchers.IO) {
        JSONObject("{\"v\":${rpc("etc_blend_new_code", JSONObject().put("p_blend", id))}}").getString("v")
    }

    suspend fun join(code: String): String = withContext(Dispatchers.IO) {
        val id = JSONObject("{\"v\":${rpc("etc_blend_join", JSONObject().put("p_code", code.trim()))}}").getString("v")
        shareTaste(id, force = true)
        runCatching { refresh(id, force = false) }
        id
    }

    /** true when the username belongs to a REPLAY account (an invitation was sent or it's already a member) */
    suspend fun invite(id: String, username: String): Boolean = withContext(Dispatchers.IO) {
        rpc("etc_blend_invite", JSONObject().put("p_blend", id).put("p_username", username.trim())).trim() == "true"
    }

    suspend fun respond(invitation: String, accept: Boolean): String? = withContext(Dispatchers.IO) {
        val raw = rpc("etc_blend_respond", JSONObject().put("p_invitation", invitation).put("p_accept", accept)).trim()
        val id = raw.trim('"').takeIf { it.isNotBlank() && it != "null" }
        if (id != null) {
            shareTaste(id, force = true)
            runCatching { refresh(id, force = false) }
        }
        id
    }

    suspend fun leave(id: String) = withContext(Dispatchers.IO) {
        rpc("etc_blend_leave", JSONObject().put("p_blend", id))
        prefs.edit().remove("taste_$id").apply()
    }

    suspend fun remove(id: String, userId: String) = withContext(Dispatchers.IO) {
        rpc("etc_blend_remove", JSONObject().put("p_blend", id).put("p_user", userId))
    }

    suspend fun rename(id: String, name: String) = withContext(Dispatchers.IO) {
        rpc("etc_blend_rename", JSONObject().put("p_blend", id).put("p_name", name))
    }

    /** "generated", "unchanged" or "waiting" (fewer than two members have shared their taste yet) */
    suspend fun refresh(id: String, force: Boolean): String = withContext(Dispatchers.IO) {
        shareTaste(id, force = false)
        JSONObject(rpc("etc_blend_generate", JSONObject().put("p_blend", id).put("p_force", force))).optString("status")
    }

    /** keeps every joined Blend current: uploads a changed taste summary and rebuilds only where something changed */
    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        if (!available || !signedIn) return@withContext
        blends().forEach { runCatching { refresh(it.id, force = false) } }
    }

    // ---- this phone's taste summary

    /**
     * Uploads this listener's taste summary for one Blend: their top songs and artists over the last 90 days, from
     * plays (time listened, repeats), likes and recency, plus the songs they've turned down so the Blend leaves them
     * out. Never the raw history. Sent only when it changed, or at most once a day otherwise.
     */
    suspend fun shareTaste(id: String, force: Boolean) = withContext(Dispatchers.IO) {
        val taste = BlendTaste.build(database, NotRecommended.songs, intelligence.dislikedArtists.value)
        val digest = sha256(taste.toString())
        val last = prefs.getString("taste_$id", null)
        val lastAt = prefs.getLong("taste_at_$id", 0L)
        if (!force && last == digest && System.currentTimeMillis() - lastAt < 86_400_000L) return@withContext
        val reply = Supabase.call(
            "POST", "/rest/v1/etc_blend_taste?on_conflict=blend_id,user_id", token(),
            JSONObject().put("blend_id", id).put("taste", taste).toString(),
            mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
        )
        if (!reply.ok) throw errorOf(reply)
        prefs.edit().putString("taste_$id", digest).putLong("taste_at_$id", System.currentTimeMillis()).apply()
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun blendOf(j: JSONObject): Blend {
        val c = j.optJSONObject("compatibility")
        val compat = c?.takeIf { it.has("score") }?.let {
            val common = it.optJSONArray("common_artists")
            BlendCompatibility(
                score = it.optInt("score"),
                artistOverlap = it.optInt("artist_overlap"),
                songOverlap = it.optInt("song_overlap"),
                commonArtists = (0 until (common?.length() ?: 0)).map { i -> common!!.getString(i) },
                sharedSongs = it.optInt("shared_songs"),
                tracks = it.optInt("tracks"),
                basis = it.optString("basis"),
            )
        }
        return Blend(
            id = j.getString("id"), name = j.optString("name"), createdAt = j.optString("created_at"),
            updatedAt = j.optString("updated_at"), generatedAt = j.optString("generated_at").takeIf { it.isNotBlank() && it != "null" },
            compatibility = compat,
        )
    }
}

// Blend.kt
// REPLAY for Windows (ETC Labs). REPLAY Blend on the backend Android uses too (docs/etc/BLEND.md): the same server
// functions, the same taste-summary format and weights, so a Blend made on either platform works on both.

package com.etclabs.replay.desktop.data

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.max

@Immutable
data class BlendInfo(val id: String, val name: String, val createdAt: String, val generatedAt: String?, val compat: JSONObject?)

@Immutable
data class BlendMember(val userId: String, val username: String, val avatarUrl: String?, val role: String, val joinedAt: String)

@Immutable
data class BlendTrack(val song: Song, val reason: String, val via: List<String>)

@Immutable
data class BlendInvite(val id: String, val blendName: String, val inviter: String?)

object Blends {
    private suspend fun token() = Account.token() ?: throw CloudException(401, "not_signed_in", "Sign in to your ETC Account to use Blend")

    private suspend fun rpc(name: String, body: JSONObject): String {
        val r = Cloud.call("POST", "/rest/v1/rpc/$name", token(), body.toString())
        if (!r.ok) throw Cloud.fail(r)
        return r.body.trim()
    }

    private suspend fun get(path: String): JSONArray {
        val r = Cloud.call("GET", path, token())
        if (!r.ok) throw Cloud.fail(r)
        return JSONArray(r.body)
    }

    private fun unquote(raw: String) = raw.trim().trim('"').takeIf { it.isNotBlank() && it != "null" }

    suspend fun list(): List<BlendInfo> = get("/rest/v1/etc_blends?select=id,name,created_at,generated_at,compatibility&order=updated_at.desc").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { BlendInfo(it.getString("id"), it.optString("name"), it.optString("created_at"), unquote(it.optString("generated_at")), it.optJSONObject("compatibility")?.takeIf { c -> c.has("score") }) }
    }

    suspend fun members(id: String): List<BlendMember> = get("/rest/v1/etc_blend_members?select=user_id,username,avatar_url,role,joined_at&blend_id=eq.$id&order=joined_at.asc").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { BlendMember(it.getString("user_id"), it.optString("username").ifBlank { "REPLAY listener" }, unquote(it.optString("avatar_url")), it.optString("role"), it.optString("joined_at")) }
    }

    suspend fun tracks(id: String): List<BlendTrack> = get("/rest/v1/etc_blend_tracks?select=song,reason,via&blend_id=eq.$id&order=position.asc").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { r ->
            val via = r.optJSONArray("via")
            Song.fromJson(r.optJSONObject("song"))?.let { BlendTrack(it, r.optString("reason"), (0 until (via?.length() ?: 0)).map { i -> via!!.getString(i) }) }
        }
    }

    suspend fun activity(id: String): List<JSONObject> = get("/rest/v1/etc_blend_activity?select=at,kind,actor,detail&blend_id=eq.$id&order=at.desc&limit=40").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    suspend fun invitations(): List<BlendInvite> {
        val me = Account.session.value?.userId ?: return emptyList()
        return get("/rest/v1/etc_blend_invitations?select=id,blend_name,inviter_username&invitee=eq.$me&status=eq.pending&order=created_at.desc").let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { BlendInvite(it.getString("id"), it.optString("blend_name"), unquote(it.optString("inviter_username"))) }
        }
    }

    suspend fun create(name: String): String = unquote(rpc("etc_blend_create", JSONObject().put("p_name", name)))!!.also { shareTaste(it, true) }
    suspend fun newCode(id: String): String = unquote(rpc("etc_blend_new_code", JSONObject().put("p_blend", id)))!!
    suspend fun preview(code: String): JSONObject = JSONObject(rpc("etc_blend_preview", JSONObject().put("p_code", code.trim())))
    suspend fun join(code: String): String = unquote(rpc("etc_blend_join", JSONObject().put("p_code", code.trim())))!!.also { shareTaste(it, true); runCatching { refresh(it, false) } }
    suspend fun invite(id: String, username: String): Boolean = rpc("etc_blend_invite", JSONObject().put("p_blend", id).put("p_username", username.trim())) == "true"
    suspend fun respond(invite: String, accept: Boolean): String? = unquote(rpc("etc_blend_respond", JSONObject().put("p_invitation", invite).put("p_accept", accept)))?.also { shareTaste(it, true); runCatching { refresh(it, false) } }
    suspend fun leave(id: String) { rpc("etc_blend_leave", JSONObject().put("p_blend", id)) }
    suspend fun remove(id: String, userId: String) { rpc("etc_blend_remove", JSONObject().put("p_blend", id).put("p_user", userId)) }
    suspend fun rename(id: String, name: String) { rpc("etc_blend_rename", JSONObject().put("p_blend", id).put("p_name", name)) }

    suspend fun refresh(id: String, force: Boolean): String {
        shareTaste(id, false)
        return JSONObject(rpc("etc_blend_generate", JSONObject().put("p_blend", id).put("p_force", force))).optString("status")
    }

    /** this PC's taste summary for one Blend, in the shared format, sent only when it changed (or daily) */
    suspend fun shareTaste(id: String, force: Boolean) = withContext(Dispatchers.IO) {
        val taste = buildTaste()
        val digest = MessageDigest.getInstance("SHA-256").digest(taste.toString().toByteArray()).joinToString("") { "%02x".format(it) }
        val last = Settings.get("taste_$id", "")
        val at = Settings.get("taste_at_$id", "0").toLongOrNull() ?: 0L
        if (!force && last == digest && System.currentTimeMillis() - at < 86_400_000L) return@withContext
        val r = Cloud.call("POST", "/rest/v1/etc_blend_taste?on_conflict=blend_id,user_id", token(), JSONObject().put("blend_id", id).put("taste", taste).toString(), mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"))
        if (!r.ok) throw Cloud.fail(r)
        Settings.put("taste_$id", digest)
        Settings.put("taste_at_$id", System.currentTimeMillis().toString())
    }

    /**
     * Built from the listener's REPLAY Cloud history and likes (the same weights as Android's BlendTaste):
     * ln(1 + plays) + 0.5 ln(1 + minutes) + 0.5 recency + 1 if liked, over the last 90 days; mostly-skipped songs count 30%.
     */
    fun buildTaste(): JSONObject {
        val now = System.currentTimeMillis()
        val window = 90L * 86_400_000L
        class Stat(val song: Song) { var plays = 0; var ms = 0L; var last = 0L; var liked = false; var score = 0.0 }
        val stats = HashMap<String, Stat>()
        Library.history.value.filter { it.playedAt >= now - window }.forEach { p ->
            stats.getOrPut(p.song.id) { Stat(p.song) }.apply { plays++; ms += p.playMs; last = max(last, p.playedAt) }
        }
        Library.liked.value.forEach { s -> stats.getOrPut(s.id) { Stat(s) }.liked = true }
        stats.values.forEach { s ->
            val recency = if (s.last <= 0) (if (s.liked) 0.5 else 0.0) else (1.0 - (now - s.last).toDouble() / window).coerceIn(0.0, 1.0)
            var score = ln(1.0 + s.plays) + 0.5 * ln(1.0 + s.ms / 60_000.0) + 0.5 * recency + if (s.liked) 1.0 else 0.0
            if (s.plays >= 2 && s.song.duration > 0 && s.ms.toDouble() / s.plays < 0.3 * s.song.duration * 1000.0 && !s.liked) score *= 0.3
            s.score = score
        }
        val ranked = stats.values.filter { it.song.title.isNotBlank() }.sortedByDescending { it.score }.take(150)
        val top = ranked.firstOrNull()?.score?.takeIf { it > 0 } ?: 1.0
        val songs = JSONArray().apply { ranked.forEach { put(JSONObject().put("id", it.song.id).put("w", Math.round(it.score / top * 1000) / 1000.0).put("song", it.song.toJson())) } }
        val byArtist = HashMap<String, Pair<String, Double>>()
        stats.values.forEach { s ->
            val name = s.song.artists.firstOrNull()?.second?.takeIf { it.isNotBlank() } ?: return@forEach
            val (n, w) = byArtist[name.lowercase()] ?: (name to 0.0)
            byArtist[name.lowercase()] = n to (w + s.score)
        }
        val ta = byArtist.entries.sortedByDescending { it.value.second }.take(60)
        val topA = ta.firstOrNull()?.value?.second?.takeIf { it > 0 } ?: 1.0
        val artists = JSONArray().apply { ta.forEach { (k, v) -> put(JSONObject().put("key", k).put("name", v.first).put("w", Math.round(v.second / topA * 1000) / 1000.0)) } }
        return JSONObject().put("songs", songs).put("artists", artists).put("skip", JSONArray())
    }
}

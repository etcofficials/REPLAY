// ListenRepository.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.listen

import com.mochyy.mochymusic.etc.account.EtcAccount
import com.mochyy.mochymusic.etc.cloud.Supabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

class ListenException(val code: String, message: String) : Exception(message)

data class ListenPerson(val userId: String?, val username: String, val avatarUrl: String?, val role: String, val status: String)

/** a session as its host or a joined guest sees it */
data class ListenSession(
    val id: String,
    val status: String,
    val isHost: Boolean,
    val invitationsOpen: Boolean,
    val requireApproval: Boolean,
    val guestsCanControl: Boolean,
    val host: ListenPerson?,
    val members: List<ListenPerson>,
    val state: ListenState,
    /** how far the server's clock is ahead of this phone's, measured from this reply */
    val clockOffsetMs: Long,
    val myStatus: String?,
)

/** what an invitation leads to, before deciding whether to join */
data class ListenPreview(
    val valid: Boolean,
    val reason: String?,
    val sessionId: String?,
    val isHost: Boolean,
    val alreadyJoined: Boolean,
    val requireApproval: Boolean,
    val hostName: String?,
    val hostAvatar: String?,
    val trackTitle: String?,
    val trackArtist: String?,
    val trackArtwork: String?,
    val playing: Boolean,
    val listeners: Int,
)

data class ListenInvite(val code: String, val expiresAtMs: Long)

/**
 * Listen Together against REPLAY Cloud (supabase/migrations/20261219*_etc_listen*). Every call goes through a server
 * function that checks who is asking; this phone never reads another account's details beyond a username and picture.
 */
@Singleton
class ListenRepository @Inject constructor(private val account: EtcAccount) {
    val available: Boolean get() = Supabase.isConfigured
    val signedIn: Boolean get() = account.session.value != null

    suspend fun token(): String = account.validToken() ?: throw ListenException("not_signed_in", "Sign in to your ETC Account to listen together")

    private suspend fun rpc(name: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val reply = Supabase.call("POST", "/rest/v1/rpc/$name", token(), body.toString())
        if (!reply.ok) {
            val message = runCatching { JSONObject(reply.body).optString("message") }.getOrNull().orEmpty()
            throw ListenException(message.ifBlank { "http_${reply.code}" }, message.ifBlank { "REPLAY Cloud answered ${reply.code}" })
        }
        reply.body
    }

    suspend fun start(requireApproval: Boolean, guestsCanControl: Boolean): Pair<ListenSession, ListenInvite> {
        val sent = System.currentTimeMillis()
        val json = JSONObject(rpc("etc_listen_start", JSONObject().put("p_require_approval", requireApproval).put("p_guests_can_control", guestsCanControl)))
        return sessionOf(json, sent) to inviteOf(json.getJSONObject("invite"))
    }

    suspend fun newInvite(session: String): ListenInvite = inviteOf(JSONObject(rpc("etc_listen_new_invite", JSONObject().put("p_session", session))))

    suspend fun settings(session: String, invitationsOpen: Boolean? = null, requireApproval: Boolean? = null, guestsCanControl: Boolean? = null): ListenSession {
        val sent = System.currentTimeMillis()
        val body = JSONObject().put("p_session", session)
            .put("p_invitations_open", invitationsOpen ?: JSONObject.NULL)
            .put("p_require_approval", requireApproval ?: JSONObject.NULL)
            .put("p_guests_can_control", guestsCanControl ?: JSONObject.NULL)
        return sessionOf(JSONObject(rpc("etc_listen_settings", body)), sent)
    }

    suspend fun respond(session: String, userId: String, accept: Boolean): ListenSession {
        val sent = System.currentTimeMillis()
        return sessionOf(JSONObject(rpc("etc_listen_respond", JSONObject().put("p_session", session).put("p_user", userId).put("p_accept", accept))), sent)
    }

    suspend fun remove(session: String, userId: String): ListenSession {
        val sent = System.currentTimeMillis()
        return sessionOf(JSONObject(rpc("etc_listen_remove", JSONObject().put("p_session", session).put("p_user", userId))), sent)
    }

    suspend fun end(session: String) {
        rpc("etc_listen_end", JSONObject().put("p_session", session))
    }

    suspend fun update(session: String, track: ListenTrack?, positionMs: Long, playing: Boolean): ListenSession {
        val sent = System.currentTimeMillis()
        val t = track?.let {
            JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist).put("album", it.album ?: JSONObject.NULL)
                .put("artwork", it.artwork ?: JSONObject.NULL).put("duration_ms", it.durationMs)
        }
        val body = JSONObject().put("p_session", session).put("p_track", t ?: JSONObject.NULL).put("p_position_ms", positionMs).put("p_playing", playing)
        return sessionOf(JSONObject(rpc("etc_listen_update", body)), sent)
    }

    /** the session now, or null when it's gone for this person (ended for them, removed, or never joined) */
    suspend fun state(session: String): ListenSession? {
        val sent = System.currentTimeMillis()
        val json = JSONObject(rpc("etc_listen_state", JSONObject().put("p_session", session)))
        return when (json.optString("status")) {
            "gone" -> null
            else -> if (json.has("track") || json.optString("my_status") == "joined") sessionOf(json, sent) else pendingOf(json)
        }
    }

    suspend fun preview(code: String): ListenPreview {
        val json = JSONObject(rpc("etc_listen_preview", JSONObject().put("p_code", code)))
        if (!json.optBoolean("valid")) {
            return ListenPreview(false, json.optString("reason").ifBlank { "invalid" }, null, false, false, false, null, null, null, null, null, false, 0)
        }
        val host = json.optJSONObject("host")
        val track = json.optJSONObject("track")
        return ListenPreview(
            valid = true, reason = null,
            sessionId = json.optString("session_id"),
            isHost = json.optBoolean("is_host"),
            alreadyJoined = json.optBoolean("already_joined"),
            requireApproval = json.optBoolean("require_approval"),
            hostName = host?.optString("username"),
            hostAvatar = host?.optStringOrNull("avatar_url"),
            trackTitle = track?.optStringOrNull("title"),
            trackArtist = track?.optStringOrNull("artist"),
            trackArtwork = track?.optStringOrNull("artwork"),
            playing = json.optBoolean("playing"),
            listeners = json.optInt("listeners"),
        )
    }

    /** joins after the person chose Join; returns the session id and "joined" or "pending" (waiting for the host) */
    suspend fun join(code: String): Pair<String, String> {
        val json = JSONObject(rpc("etc_listen_join", JSONObject().put("p_code", code)))
        return json.getString("session_id") to json.getString("status")
    }

    suspend fun leave(session: String) {
        rpc("etc_listen_leave", JSONObject().put("p_session", session))
    }

    // ---- parsing

    private fun pendingOf(json: JSONObject) = ListenSession(
        id = json.optString("session_id"), status = json.optString("status"), isHost = false,
        invitationsOpen = false, requireApproval = true, guestsCanControl = false, host = null, members = emptyList(),
        state = ListenState(null, 0, false, 0, -1), clockOffsetMs = 0, myStatus = json.optStringOrNull("my_status"),
    )

    companion object {
        fun inviteOf(json: JSONObject) = ListenInvite(json.getString("code"), parseTime(json.optString("expires_at")))

        /** a session reply; [sentAtMs] is when the request left, so the server clock offset allows for half the round trip */
        fun sessionOf(json: JSONObject, sentAtMs: Long, receivedAtMs: Long = System.currentTimeMillis()): ListenSession {
            val serverNow = parseTime(json.optString("server_now"))
            val localMid = sentAtMs + (receivedAtMs - sentAtMs) / 2
            return ListenSession(
                id = json.optString("session_id"),
                status = json.optString("status"),
                isHost = json.optBoolean("is_host"),
                invitationsOpen = json.optBoolean("invitations_open"),
                requireApproval = json.optBoolean("require_approval"),
                guestsCanControl = json.optBoolean("guests_can_control"),
                host = json.optJSONObject("host")?.let { ListenPerson(null, it.optString("username"), it.optStringOrNull("avatar_url"), "host", "joined") },
                members = json.optJSONArray("members").orEmpty().map {
                    ListenPerson(it.optStringOrNull("user_id"), it.optString("username"), it.optStringOrNull("avatar_url"), it.optString("role"), it.optString("status"))
                },
                state = stateOf(json),
                clockOffsetMs = if (serverNow > 0) serverNow - localMid else 0,
                myStatus = json.optStringOrNull("my_status"),
            )
        }

        /** the playback part of a session row, from a function reply or a realtime change (same column names) */
        fun stateOf(json: JSONObject) = ListenState(
            track = json.optJSONObject("track")?.let {
                ListenTrack(
                    id = it.optString("id"), title = it.optString("title"), artist = it.optString("artist"),
                    album = it.optStringOrNull("album"), artwork = it.optStringOrNull("artwork"), durationMs = it.optLong("duration_ms"),
                )
            }?.takeIf { it.id.isNotBlank() },
            positionMs = json.optLong("position_ms"),
            playing = json.optBoolean("playing"),
            stateAtMs = parseTime(json.optString("state_at")),
            version = json.optLong("state_version"),
        )

        fun parseTime(text: String?): Long = runCatching { Instant.parse(text!!.replace(' ', 'T').let { if (it.endsWith("+00")) "${it}:00" else it }).toEpochMilli() }
            .recoverCatching { java.time.OffsetDateTime.parse(text!!).toInstant().toEpochMilli() }
            .getOrDefault(0L)

        private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
        private fun JSONArray?.orEmpty(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    }
}

// EtcLegacy.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.android.EntryPointAccessors
import androidx.core.content.edit
import com.mochyy.mochymusic.etc.cloud.Supabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** a listening total someone had before REPLAY, restored to their account (for example Kurox's from Mochy 8.5.2) */
data class LegacyProfile(
    val username: String,
    val sourceApp: String,
    val sourceVersion: String,
    val listeningMs: Long,
    val claimedAt: String?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("username", username).put("source_app", sourceApp).put("source_version", sourceVersion)
        .put("listening_ms", listeningMs).put("claimed_at", claimedAt)

    companion object {
        fun fromJson(json: JSONObject) = LegacyProfile(
            username = json.getString("username"),
            sourceApp = json.optString("source_app"),
            sourceVersion = json.optString("source_version"),
            listeningMs = json.optLong("listening_ms").coerceAtLeast(0L),
            claimedAt = json.optString("claimed_at").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}

/** the restored legacy total of the signed-in account, 0 for everyone else; added to the profile's all-time listening */
@Composable
fun rememberLegacyListeningMs(): Long {
    val context = LocalContext.current
    val legacy = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, EtcEntryPoint::class.java).etcLegacy()
    }
    val profile by legacy.profile.collectAsState()
    return profile?.listeningMs ?: 0L
}

/** what the server said about a name someone typed */
sealed interface LegacyLookup {
    data object NotReserved : LegacyLookup
    data object Waiting : LegacyLookup
    data object AlreadyYours : LegacyLookup
    data object ClaimedByAnother : LegacyLookup
    data object Locked : LegacyLookup
}

/** how a claim went; the reasons come from claim_legacy_profile() on the server */
sealed interface LegacyClaim {
    data class Restored(val profile: LegacyProfile) : LegacyClaim
    data class Refused(val reason: String) : LegacyClaim
}

/**
 * Reserved legacy profiles. Nothing here knows any name or code: the server holds the reserved names, a bcrypt hash of
 * each recovery code, the rate limits and the audit trail (supabase/migrations/20261213000000_replay_legacy_profiles.sql).
 * The app asks whether a name is reserved, sends the code the person types, and keeps a copy of the restored total
 * for the signed-in account only. It's forgotten on sign-out, so nobody else using the phone sees it, and fetched
 * again on any phone that signs in to the same account.
 */
@Singleton
class EtcLegacy @Inject constructor(
    @ApplicationContext context: Context,
    private val account: EtcAccount,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
    private val _profile = MutableStateFlow(load(account.session.value?.userId))
    val profile: StateFlow<LegacyProfile?> = _profile.asStateFlow()

    init {
        scope.launch {
            account.session.distinctUntilChangedBy { it?.userId }.collect { session ->
                if (session == null) forget() else {
                    if (prefs.getString(OwnerKey, null) != session.userId) _profile.value = null
                    runCatching { refresh() }.onFailure { Timber.tag(Tag).d(it, "couldn't fetch the legacy profile") }
                }
            }
        }
    }

    suspend fun lookUp(username: String): LegacyLookup {
        val token = account.validToken() ?: error("Sign in to your REPLAY Account first")
        val reply = Supabase.call("POST", "/rest/v1/rpc/legacy_profile_status", token, JSONObject().put("p_username", username.trim()).toString())
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        val json = JSONObject(reply.body)
        return when {
            !json.optBoolean("reserved") -> LegacyLookup.NotReserved
            json.optBoolean("yours") -> LegacyLookup.AlreadyYours
            json.optBoolean("claimed") -> LegacyLookup.ClaimedByAnother
            json.optBoolean("locked") -> LegacyLookup.Locked
            else -> LegacyLookup.Waiting
        }
    }

    suspend fun claim(username: String, code: String): LegacyClaim {
        val token = account.validToken() ?: error("Sign in to your REPLAY Account first")
        val userId = account.session.value?.userId ?: error("Sign in to your REPLAY Account first")
        val reply = Supabase.call(
            "POST", "/rest/v1/rpc/claim_legacy_profile", token,
            JSONObject().put("p_username", username.trim()).put("p_code", code.trim()).toString(),
        )
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        val json = JSONObject(reply.body)
        if (!json.optBoolean("ok")) return LegacyClaim.Refused(json.optString("reason", "unknown"))
        val restored = LegacyProfile.fromJson(json.getJSONObject("profile"))
        keep(restored, userId)
        return LegacyClaim.Restored(restored)
    }

    /** the account's claimed profile from the server, or none */
    suspend fun refresh() {
        val token = account.validToken() ?: return
        val userId = account.session.value?.userId ?: return
        val reply = Supabase.call("POST", "/rest/v1/rpc/my_legacy_profile", token, "{}")
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        val body = reply.body.trim()
        if (body.isEmpty() || body == "null") {
            forget()
        } else {
            keep(LegacyProfile.fromJson(JSONObject(body)), userId)
        }
    }

    private fun keep(profile: LegacyProfile, userId: String) {
        prefs.edit(commit = true) { putString(ProfileKey, profile.toJson().toString()).putString(OwnerKey, userId) }
        _profile.value = profile
    }

    private fun forget() {
        prefs.edit(commit = true) { remove(ProfileKey).remove(OwnerKey) }
        _profile.value = null
    }

    private fun load(userId: String?): LegacyProfile? = runCatching {
        if (userId == null || prefs.getString(OwnerKey, null) != userId) return@runCatching null
        prefs.getString(ProfileKey, null)?.let { LegacyProfile.fromJson(JSONObject(it)) }
    }.getOrNull()

    companion object {
        private const val Tag = "EtcLegacy"
        private const val PrefsName = "etc_legacy"
        private const val ProfileKey = "profile"
        private const val OwnerKey = "owner"
    }
}

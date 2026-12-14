// EtcAccount.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.content.Context
import androidx.core.content.edit
import com.mochyy.mochymusic.etc.cloud.Supabase
import com.mochyy.mochymusic.utils.SecretVault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** Where signing in to an ETC Account is, for the account pages. */
sealed interface EtcSignIn {
    data object Idle : EtcSignIn
    /** talking to REPLAY Cloud */
    data object Working : EtcSignIn
    data class Failed(val message: String) : EtcSignIn
}

/**
 * whether a username can be had in REPLAY Cloud, as the sign-up page shows it: Taken means an account has it (so it may
 * be the person's own, and signing in is offered), Reserved that it's kept for REPLAY and ETC Labs
 */
enum class UsernameAvailability { NotChecked, Checking, Available, Taken, Reserved, Offline }

/** a new account's recovery codes, to show once; REPLAY Cloud keeps only their hashes */
data class NewAccount(val session: EtcSession, val recoveryCodes: List<String>)

/** a signed-in ETC Account: Supabase's session for it, and who it is */
data class EtcSession(
    val accessToken: String,
    val refreshToken: String,
    /** epoch millis */
    val expiresAt: Long,
    val userId: String,
    val email: String?,
    /** the account's username */
    val name: String?,
    val avatarUrl: String?,
    val createdAt: String?,
    /** the account's REPLAY ID (11 digits) */
    val replayId: String? = null,
    /** the day the account joined REPLAY, yyyy-mm-dd */
    val joinedOn: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("access_token", accessToken).put("refresh_token", refreshToken).put("expires_at_ms", expiresAt)
        .put("user_id", userId).put("email", email).put("name", name).put("avatar_url", avatarUrl).put("created_at", createdAt)
        .put("replay_id", replayId).put("joined_on", joinedOn)

    companion object {
        fun fromJson(json: JSONObject) = EtcSession(
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            expiresAt = json.getLong("expires_at_ms"),
            userId = json.getString("user_id"),
            email = json.optString("email").takeIf { it.isNotBlank() && it != "null" },
            name = json.optString("name").takeIf { it.isNotBlank() && it != "null" },
            avatarUrl = json.optString("avatar_url").takeIf { it.isNotBlank() && it != "null" },
            createdAt = json.optString("created_at").takeIf { it.isNotBlank() && it != "null" },
            replayId = json.optString("replay_id").takeIf { it.isNotBlank() && it != "null" },
            joinedOn = json.optString("joined_on").takeIf { it.isNotBlank() && it != "null" },
        )

        /** a Supabase Auth token reply (or an account function's, which adds username and replay_id) */
        fun fromTokenReply(reply: JSONObject, nowMs: Long, previous: EtcSession? = null): EtcSession {
            val user = reply.getJSONObject("user")
            // the server sets the username and REPLAY ID in app_metadata (only it can); user_metadata is a display copy
            val trusted = user.optJSONObject("app_metadata") ?: JSONObject()
            val meta = user.optJSONObject("user_metadata") ?: JSONObject()
            // a placeholder sign-in address is no one's email, so it's never shown
            val email = user.optString("email").takeIf { it.isNotBlank() && !it.endsWith(PlaceholderDomain) }
            return EtcSession(
                accessToken = reply.getString("access_token"),
                refreshToken = reply.getString("refresh_token"),
                expiresAt = nowMs + reply.optLong("expires_in", 3600L) * 1000L,
                userId = user.getString("id"),
                email = email,
                name = reply.optString("username").ifBlank { trusted.optString("username") }.ifBlank { previous?.name.orEmpty() }.ifBlank { null },
                avatarUrl = meta.optString("avatar_url").ifBlank { previous?.avatarUrl.orEmpty() }.ifBlank { null },
                createdAt = user.optString("created_at").ifBlank { null },
                replayId = reply.optString("replay_id").takeIf { it.isNotBlank() && it != "null" }
                    ?: trusted.optString("replay_id").takeIf { it.isNotBlank() } ?: previous?.replayId,
                joinedOn = reply.optString("joined_on").takeIf { it.isNotBlank() && it != "null" }
                    ?: trusted.optString("joined_on").takeIf { it.isNotBlank() && it != "null" } ?: previous?.joinedOn,
            )
        }

        const val PlaceholderDomain = "@users.replay.invalid"
    }
}

/**
 * ETC Account: optional username and password sign-in for REPLAY, through REPLAY Cloud (Supabase).
 *
 * Signing up, signing in and recovering go through REPLAY Cloud's account functions (supabase/functions/account-*),
 * which map the username to the account on the server, rate limit tries and keep recovery codes as hashes. The
 * password goes to them over HTTPS and is stored only as Supabase Auth's hash; REPLAY never keeps it. What comes back
 * is Supabase's own session, kept sealed with the app's keystore-backed SecretVault. Every REPLAY Cloud call carries
 * that session's access token, which Supabase verifies before Row Level Security lets the call near any data. Nothing
 * in REPLAY needs an account: playback, the library and every setting work the same without one.
 */
@Singleton
class EtcAccount @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE) }
    private val refreshLock = Mutex()

    private val _session = MutableStateFlow(loadSession())
    val session: StateFlow<EtcSession?> = _session.asStateFlow()

    init {
        // REPLAY account spaces: the library and settings open are this person's (the first run settles who owns
        // what's already here)
        AccountSpaces.noteSignedIn(context, _session.value?.userId)
    }

    private val _signIn = MutableStateFlow<EtcSignIn>(EtcSignIn.Idle)
    val signIn: StateFlow<EtcSignIn> = _signIn.asStateFlow()

    val isConfigured: Boolean get() = Supabase.isConfigured

    fun dismissProblem() {
        if (_signIn.value is EtcSignIn.Failed) _signIn.value = EtcSignIn.Idle
    }

    /**
     * whether [username] is free in REPLAY Cloud, and if not, why: an account has it or it's reserved. REPLAY Cloud
     * decides (etc_username_status); NotChecked in a build without it
     */
    suspend fun usernameAvailability(username: String): UsernameAvailability {
        if (!isConfigured) return UsernameAvailability.NotChecked
        if (UsernameRules.check(username) == UsernameProblem.Reserved) return UsernameAvailability.Reserved
        if (UsernameRules.check(username) != null) return UsernameAvailability.NotChecked
        val body = JSONObject().put("p_username", username.trim()).toString()
        return try {
            val reply = Supabase.call("POST", "/rest/v1/rpc/etc_username_status", body = body)
            when {
                reply.ok -> when (reply.body.trim().trim('"')) {
                    "available" -> UsernameAvailability.Available
                    "reserved" -> UsernameAvailability.Reserved
                    "taken" -> UsernameAvailability.Taken
                    else -> UsernameAvailability.NotChecked
                }
                // a REPLAY Cloud from before etc_username_status only says yes or no
                reply.code == 404 -> {
                    val old = Supabase.call("POST", "/rest/v1/rpc/etc_username_available", body = body)
                    if (!old.ok) UsernameAvailability.Offline
                    else if (old.body.trim() == "true") UsernameAvailability.Available else UsernameAvailability.Taken
                }
                else -> UsernameAvailability.Offline
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UsernameAvailability.Offline
        }
    }

    /**
     * Creates the account. [replayId] and [joinedOn] are the phone's own profile's, kept when REPLAY Cloud can (the
     * ID isn't taken); the account's actual ID comes back in the session. [email] is optional, for recovery by email.
     */
    suspend fun register(username: String, password: String, email: String?, replayId: String?, joinedOn: String?): Result<NewAccount> =
        accountCall {
            val body = JSONObject().put("username", username.trim()).put("password", password)
            email?.takeIf { it.contains('@') }?.let { body.put("email", it.trim()) }
            replayId?.takeIf { it.length == 11 }?.let { body.put("replay_id", it) }
            joinedOn?.let { body.put("joined_on", it) }
            val reply = Supabase.call("POST", "/functions/v1/account-register", body = body.toString())
            val json = JSONObject(reply.body.ifBlank { "{}" })
            if (!reply.ok) error(problemText(json.optString("error"), reply.code))
            // the new account's recovery codes come next on screen: switching libraries waits until they're saved
            AccountSpaces.holdForRecoveryCodes = true
            val session = save(EtcSession.fromTokenReply(json, System.currentTimeMillis()))
            val codes = json.optJSONArray("recovery_codes")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            NewAccount(session, codes)
        }

    suspend fun signIn(username: String, password: String): Result<EtcSession> = accountCall {
        val reply = Supabase.call(
            "POST", "/functions/v1/account-login",
            body = JSONObject().put("username", username.trim()).put("password", password).toString(),
        )
        val json = JSONObject(reply.body.ifBlank { "{}" })
        if (!reply.ok) error(problemText(json.optString("error"), reply.code))
        save(EtcSession.fromTokenReply(json, System.currentTimeMillis()))
    }

    /** a new password with one of the recovery codes; every other session of the account is ended */
    suspend fun recover(username: String, code: String, newPassword: String): Result<EtcSession> = accountCall {
        val reply = Supabase.call(
            "POST", "/functions/v1/account-recover",
            body = JSONObject().put("username", username.trim()).put("code", code.trim()).put("new_password", newPassword).toString(),
        )
        val json = JSONObject(reply.body.ifBlank { "{}" })
        if (!reply.ok) error(problemText(json.optString("error"), reply.code))
        save(EtcSession.fromTokenReply(json, System.currentTimeMillis()))
    }

    /** a new password for the signed-in account */
    suspend fun changePassword(newPassword: String): Result<Unit> = accountCall {
        require(newPassword.length >= 8) { "A password needs at least 8 characters." }
        val token = validToken() ?: error("You're not signed in")
        val reply = Supabase.call("PUT", "/auth/v1/user", token, JSONObject().put("password", newPassword).toString())
        if (!reply.ok) error(problemText("", reply.code))
    }

    private suspend fun <T> accountCall(block: suspend () -> T): Result<T> {
        if (!isConfigured) return Result.failure(IllegalStateException("Accounts aren't available in this version of REPLAY."))
        _signIn.value = EtcSignIn.Working
        return try {
            Result.success(block()).also { _signIn.value = EtcSignIn.Idle }
        } catch (e: CancellationException) {
            _signIn.value = EtcSignIn.Idle
            throw e
        } catch (e: Exception) {
            Timber.tag(Tag).w(e, "ETC Account call failed")
            val message = (e as? IllegalStateException)?.message ?: "Couldn't reach REPLAY Cloud. Check your connection and try again."
            _signIn.value = EtcSignIn.Failed(message)
            Result.failure(IllegalStateException(message, e))
        }
    }

    // what the account functions' error codes mean, in plain words
    private fun problemText(code: String, status: Int): String = when {
        code == "username_taken" -> "That username already has a REPLAY account. If it's yours, sign in instead."
        code == "username_reserved" -> "That name is reserved for REPLAY and ETC Labs. Choose another."
        code.startsWith("username_") -> "That username doesn't follow the rules: 3 to 20 letters, numbers, _ or ."
        code == "password_too_short" -> "A password needs at least 8 characters."
        code == "password_too_long" -> "That password is too long."
        code == "password_edge_spaces" -> "A password can't start or end with a space."
        code == "wrong_credentials" -> "Wrong username or password."
        code == "wrong_code" -> "That recovery code isn't right, or it was already used."
        code == "rate_limited" || status == 429 -> "Too many tries. Wait a while and try again."
        status >= 500 -> "REPLAY Cloud couldn't do that just now. Try again in a moment."
        else -> "That didn't work ($status). Try again."
    }

    /**
     * An access token good for at least another minute, renewed with the refresh token when it isn't; null when
     * signed out, or when Supabase says the session is gone (then the account page shows signed out).
     */
    suspend fun validToken(): String? = refreshLock.withLock {
        val current = _session.value ?: return null
        if (current.expiresAt - System.currentTimeMillis() > 60_000L) return current.accessToken
        val reply = Supabase.call(
            "POST", "/auth/v1/token?grant_type=refresh_token",
            body = JSONObject().put("refresh_token", current.refreshToken).toString(),
        )
        when {
            reply.ok -> save(EtcSession.fromTokenReply(JSONObject(reply.body), System.currentTimeMillis(), previous = current)).accessToken
            // the refresh token was revoked (signed out everywhere, account deleted): this phone is signed out too
            reply.code == 400 || reply.code == 401 || reply.code == 403 -> {
                clear()
                null
            }
            else -> throw Supabase.HttpException(reply.code, reply.body)
        }
    }

    /** reads the account's username and REPLAY ID again from REPLAY Cloud */
    suspend fun refreshProfile() {
        val token = validToken() ?: return
        val current = _session.value ?: return
        val reply = Supabase.call("GET", "/rest/v1/etc_profiles?select=username,replay_id,avatar_url,joined_on&user_id=eq.${current.userId}", token)
        if (!reply.ok) return
        val row = org.json.JSONArray(reply.body).optJSONObject(0) ?: return
        save(
            current.copy(
                name = row.optString("username").takeIf { it.isNotBlank() && it != "null" } ?: current.name,
                replayId = row.optString("replay_id").takeIf { it.isNotBlank() && it != "null" } ?: current.replayId,
                avatarUrl = row.optString("avatar_url").takeIf { it.isNotBlank() && it != "null" } ?: current.avatarUrl,
                joinedOn = row.optString("joined_on").takeIf { it.isNotBlank() && it != "null" } ?: current.joinedOn,
            ),
        )
    }

    /** ends the session on this phone; [everywhere] also ends it on every other device (Supabase's global sign-out) */
    suspend fun signOut(everywhere: Boolean = false) {
        val token = runCatching { validToken() }.getOrNull()
        if (token != null) {
            runCatching { Supabase.call("POST", "/auth/v1/logout?scope=${if (everywhere) "global" else "local"}", token) }
                .onFailure { Timber.tag(Tag).d(it, "logout call failed, signing out locally anyway") }
        }
        clear()
    }

    /**
     * Deletes the REPLAY Account and everything REPLAY Cloud holds for it, through the delete-account Edge Function (the
     * only place the service-role key exists). Local music, playlists and history on this phone stay.
     */
    suspend fun deleteAccount(): Result<Unit> = runCatching {
        val token = validToken() ?: error("You're not signed in")
        val userId = _session.value?.userId ?: error("You're not signed in")
        val reply = Supabase.call("POST", "/functions/v1/delete-account", token, JSONObject().put("confirm", userId).toString())
        if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
        clear()
    }

    private fun save(session: EtcSession): EtcSession {
        prefs.edit(commit = true) { putString(SessionKey, SecretVault.seal(session.toJson().toString(), VaultDomain)) }
        _session.value = session
        // another person than the library open: their settings are swapped now, their library opens on the
        // restart Home makes as soon as it's shown (after any recovery codes)
        AccountSpaces.noteSignedIn(context, session.userId)
        AccountSpaces.restartWhenSafe(context)
        return session
    }

    private fun clear() {
        prefs.edit(commit = true) { remove(SessionKey) }
        _session.value = null
        // signed out: nothing of this account stays in view; REPLAY restarts into the guest library (this account's
        // library and settings wait, untouched, for it to sign in again)
        if (AccountSpaces.noteSignedIn(context, null)) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ AccountSpaces.restart(context) }, 300)
        }
    }

    private fun loadSession(): EtcSession? = runCatching {
        prefs.getString(SessionKey, null)?.let { SecretVault.open(it, VaultDomain) }?.let { EtcSession.fromJson(JSONObject(it)) }
    }.getOrNull()

    companion object {
        private const val Tag = "EtcAccount"
        private const val PrefsName = "etc_account"
        private const val SessionKey = "session"
        private const val VaultDomain = "etc_account"
    }
}

// EtcAccount.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.mochyy.mochymusic.etc.cloud.Supabase
import com.mochyy.mochymusic.utils.Pkce
import com.mochyy.mochymusic.utils.SecretVault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** Where signing in to a REPLAY Account is, for the account page. */
sealed interface EtcSignIn {
    data object Idle : EtcSignIn
    /** Google's page is open in the browser */
    data object InBrowser : EtcSignIn
    /** back from the browser, swapping the one-time code for a session */
    data object Finishing : EtcSignIn
    data class Failed(val message: String) : EtcSignIn
}

/** a signed-in REPLAY Account: Supabase's session for it, and what Google shared about the person */
data class EtcSession(
    val accessToken: String,
    val refreshToken: String,
    /** epoch millis */
    val expiresAt: Long,
    val userId: String,
    val email: String?,
    val name: String?,
    val avatarUrl: String?,
    val createdAt: String?,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("access_token", accessToken).put("refresh_token", refreshToken).put("expires_at_ms", expiresAt)
        .put("user_id", userId).put("email", email).put("name", name).put("avatar_url", avatarUrl).put("created_at", createdAt)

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
        )

        /** a Supabase Auth token reply: the tokens plus the user it belongs to */
        fun fromTokenReply(reply: JSONObject, nowMs: Long): EtcSession {
            val user = reply.getJSONObject("user")
            val meta = user.optJSONObject("user_metadata") ?: JSONObject()
            return EtcSession(
                accessToken = reply.getString("access_token"),
                refreshToken = reply.getString("refresh_token"),
                expiresAt = nowMs + reply.optLong("expires_in", 3600L) * 1000L,
                userId = user.getString("id"),
                email = user.optString("email").ifBlank { meta.optString("email") }.ifBlank { null },
                name = meta.optString("full_name").ifBlank { meta.optString("name") }.ifBlank { null },
                avatarUrl = meta.optString("avatar_url").ifBlank { meta.optString("picture") }.ifBlank { null },
                createdAt = user.optString("created_at").ifBlank { null },
            )
        }
    }
}

/**
 * REPLAY Account: optional sign-in with Google, through Supabase Auth.
 *
 * The sign-in happens on Google's own page in the browser (OAuth with PKCE), so REPLAY never sees a Google
 * password and ships no secret. Supabase checks Google's answer on its server and hands back its own session for
 * the user; every REPLAY Cloud call carries that session's access token, which Supabase verifies before Row Level
 * Security lets the call near any data. Tokens are kept sealed with the app's keystore-backed SecretVault.
 * Nothing in REPLAY needs an account: playback and the local library work the same without one.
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

    private val _signIn = MutableStateFlow<EtcSignIn>(EtcSignIn.Idle)
    val signIn: StateFlow<EtcSignIn> = _signIn.asStateFlow()

    val isConfigured: Boolean get() = Supabase.isConfigured

    /** the page to open in the browser; the pkce verifier is saved first since android may close REPLAY meanwhile */
    fun signInUri(): Uri {
        val verifier = Pkce.randomCode(48)
        prefs.edit(commit = true) { putString(VerifierKey, SecretVault.seal(verifier, VaultDomain)) }
        _signIn.value = EtcSignIn.InBrowser
        return Uri.parse("${Supabase.url}/auth/v1/authorize").buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", RedirectUri)
            .appendQueryParameter("code_challenge", Pkce.challengeOf(verifier))
            .appendQueryParameter("code_challenge_method", "s256")
            .build()
    }

    /** the browser came back without finishing (closed, or the redirect never landed) */
    fun cancelWaiting() {
        if (_signIn.value == EtcSignIn.InBrowser) _signIn.value = EtcSignIn.Idle
    }

    fun dismissProblem() {
        if (_signIn.value is EtcSignIn.Failed) _signIn.value = EtcSignIn.Idle
    }

    /** called by EtcAuthActivity with replay-auth://callback?code=... */
    fun handleRedirect(redirect: Uri) {
        scope.launch { finish(redirect) }
    }

    private suspend fun finish(redirect: Uri) {
        val code = redirect.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            val error = redirect.getQueryParameter("error_description") ?: redirect.getQueryParameter("error")
            _signIn.value = EtcSignIn.Failed(
                if (error == null || error.contains("denied", ignoreCase = true)) "Sign-in was cancelled, so you're not signed in."
                else "Google sign-in didn't finish: $error",
            )
            return
        }
        val verifier = prefs.getString(VerifierKey, null)?.let { SecretVault.open(it, VaultDomain) }
        prefs.edit { remove(VerifierKey) }
        if (verifier == null) {
            _signIn.value = EtcSignIn.Failed("That sign-in link was started somewhere else. Try Continue with Google again.")
            return
        }
        _signIn.value = EtcSignIn.Finishing
        try {
            val reply = Supabase.call(
                "POST", "/auth/v1/token?grant_type=pkce",
                body = JSONObject().put("auth_code", code).put("code_verifier", verifier).toString(),
            )
            if (!reply.ok) throw Supabase.HttpException(reply.code, reply.body)
            save(EtcSession.fromTokenReply(JSONObject(reply.body), System.currentTimeMillis()))
            _signIn.value = EtcSignIn.Idle
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(Tag).w(e, "REPLAY Account sign-in failed")
            _signIn.value = EtcSignIn.Failed("Couldn't finish signing in. Check your connection and try again.")
        }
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
            reply.ok -> save(EtcSession.fromTokenReply(JSONObject(reply.body), System.currentTimeMillis())).accessToken
            // the refresh token was revoked (signed out everywhere, account deleted): this phone is signed out too
            reply.code == 400 || reply.code == 401 || reply.code == 403 -> {
                clear()
                null
            }
            else -> throw Supabase.HttpException(reply.code, reply.body)
        }
    }

    /** reads the user again, for a changed name or picture */
    suspend fun refreshProfile() {
        val token = validToken() ?: return
        val reply = Supabase.call("GET", "/auth/v1/user", token)
        if (!reply.ok) return
        val user = JSONObject(reply.body)
        val meta = user.optJSONObject("user_metadata") ?: JSONObject()
        _session.value?.let { current ->
            save(
                current.copy(
                    email = user.optString("email").ifBlank { current.email },
                    name = meta.optString("full_name").ifBlank { meta.optString("name") }.ifBlank { current.name },
                    avatarUrl = meta.optString("avatar_url").ifBlank { meta.optString("picture") }.ifBlank { current.avatarUrl },
                ),
            )
        }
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
        return session
    }

    private fun clear() {
        prefs.edit(commit = true) { remove(SessionKey).remove(VerifierKey) }
        _session.value = null
    }

    private fun loadSession(): EtcSession? = runCatching {
        prefs.getString(SessionKey, null)?.let { SecretVault.open(it, VaultDomain) }?.let { EtcSession.fromJson(JSONObject(it)) }
    }.getOrNull()

    companion object {
        private const val Tag = "EtcAccount"
        private const val PrefsName = "etc_account"
        private const val SessionKey = "session"
        private const val VerifierKey = "pkce_verifier"
        private const val VaultDomain = "etc_account"

        /** must be listed under Authentication, URL Configuration, Redirect URLs in the Supabase project */
        const val RedirectUri = "replay-auth://callback"
    }
}

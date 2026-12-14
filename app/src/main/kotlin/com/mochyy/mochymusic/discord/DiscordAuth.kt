// DiscordAuth.kt

package com.mochyy.mochymusic.discord

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.constants.DiscordAccessTokenKey
import com.mochyy.mochymusic.constants.DiscordLoginDoneKey
import com.mochyy.mochymusic.constants.DiscordLoginStateKey
import com.mochyy.mochymusic.constants.DiscordLoginVerifierKey
import com.mochyy.mochymusic.constants.DiscordProfileKey
import com.mochyy.mochymusic.constants.DiscordRefreshTokenKey
import com.mochyy.mochymusic.constants.DiscordTokenExpiresAtKey
import com.mochyy.mochymusic.utils.Pkce
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Where a Discord sign-in is, for the Discord page. */
sealed interface DiscordLogin {
    data object Idle : DiscordLogin
    /** Discord's page is open in the browser */
    data object InBrowser : DiscordLogin
    /** back from the browser, swapping the code for a token */
    data object Finishing : DiscordLogin
    data class Failed(val message: String) : DiscordLogin
}

// signing in to discord on discord's own page in the browser, oauth with pkce so no secret ships inside mochy and the password never passes through it, discord sends the browser back to the callback and the login activity hands that to finish
@Singleton
class DiscordAuth @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshing = Mutex()

    private val _login = MutableStateFlow<DiscordLogin>(DiscordLogin.Idle)
    val login: StateFlow<DiscordLogin> = _login.asStateFlow()

    val isConfigured: Boolean get() = ClientId.isNotBlank()

    val signedIn: Flow<Boolean> = context.dataStore.data
        .map { it[DiscordAccessTokenKey] != null }
        .distinctUntilChanged()

    val profile: Flow<DiscordProfile?> = context.dataStore.data
        .map { it[DiscordProfileKey] }
        .distinctUntilChanged()
        .map { DiscordProfile.fromJson(it) }

    // callbacks being handled right now, so the same one arriving twice is only handled once
    private val handling = Mutex()

    // the page to send the user to; the state and the pkce verifier are saved (sealed) first, since android may close
    // REPLAY while the browser is in front. Each sign-in is its own transaction (DiscordOAuthTransactions)
    suspend fun loginUri(): Uri {
        val state = Pkce.randomCode(24)
        val verifier = Pkce.randomCode(64)
        val started = DiscordTransaction(state, verifier, System.currentTimeMillis())
        context.dataStore.edit {
            it[DiscordLoginStateKey] = DiscordOAuthTransactions.encode(DiscordOAuthTransactions.begin(pending(it), started))
            it.remove(DiscordLoginVerifierKey)
        }
        _login.value = DiscordLogin.InBrowser
        val url = DiscordOAuthRequest.authorizeUrl(ClientId, state, verifier)
        // the request's shape for diagnosis: its scopes and redirect, never the state or the PKCE values
        Timber.tag(LogTag).i("Discord authorize: scope=%s redirect_uri=%s", DiscordOAuthRequest.Scopes.joinToString(" "), RedirectUri)
        return Uri.parse(url)
    }

    /** For [DiscordLoginActivity], which closes straight away while this carries on. */
    fun handleRedirect(redirect: Uri) {
        scope.launch { finish(redirect) }
    }

    /**
     * Discord's callback. It's matched to the transaction it belongs to; only the category of a refusal is logged,
     * never the code, state, verifier or tokens. The transaction stays until the token exchange is done, so the
     * verifier is there for it, and is then ended either way (a code works only once). The same callback twice (an
     * activity recreated, a link opened again) is recognised and ignored.
     */
    suspend fun finish(redirect: Uri): Unit = handling.withLock {
        val prefs = context.dataStore.data.first()
        val now = System.currentTimeMillis()
        val outcome = DiscordOAuthTransactions.check(
            pending = pending(prefs),
            completed = DiscordOAuthTransactions.decodeCompleted(prefs[DiscordLoginDoneKey]),
            now = now,
            state = redirect.getQueryParameter("state"),
            code = redirect.getQueryParameter("code"),
            error = redirect.getQueryParameter("error"),
        )
        Timber.tag(LogTag).i("Discord callback: ${outcome.javaClass.simpleName}")
        when (outcome) {
            is DiscordCallbackCheck.Accepted -> exchange(outcome)
            is DiscordCallbackCheck.Denied -> {
                endTransactionFor(redirect)
                _login.value = DiscordLogin.Failed(messageFor(DiscordOAuthError.of(outcome.error), outcome.error))
            }
            DiscordCallbackCheck.Duplicate -> Unit
            DiscordCallbackCheck.TransactionMissing -> _login.value = DiscordLogin.Failed(
                "REPLAY wasn't expecting that Discord sign-in. Tap Link Discord Account to start again.",
            )
            DiscordCallbackCheck.Expired -> {
                context.dataStore.edit { it[DiscordLoginStateKey] = DiscordOAuthTransactions.encode(DiscordOAuthTransactions.live(pending(it), now)) }
                _login.value = DiscordLogin.Failed("That sign-in took longer than 15 minutes and expired. Tap Link Discord Account to try again.")
            }
            DiscordCallbackCheck.StateMismatch -> _login.value = DiscordLogin.Failed(
                "That Discord sign-in didn't match the one REPLAY started. Tap Link Discord Account to try again.",
            )
            DiscordCallbackCheck.VerifierMissing -> {
                endTransactionFor(redirect)
                _login.value = DiscordLogin.Failed("REPLAY lost track of that sign-in. Tap Link Discord Account to try again.")
            }
            DiscordCallbackCheck.Malformed -> _login.value = DiscordLogin.Failed(
                "Discord's answer was incomplete. Tap Link Discord Account to try again.",
            )
        }
        Unit
    }

    // the code for tokens, with the verifier of the transaction it belongs to
    private suspend fun exchange(accepted: DiscordCallbackCheck.Accepted) {
        _login.value = DiscordLogin.Finishing
        try {
            val reply = DiscordHttp.postForm(
                "/oauth2/token",
                mapOf(
                    "client_id" to ClientId,
                    "grant_type" to "authorization_code",
                    "code" to accepted.code,
                    "redirect_uri" to RedirectUri,
                    "code_verifier" to accepted.transaction.verifier,
                ),
            )
            if (!reply.ok) {
                // Discord's error code only (invalid_grant and the like); the reply never holds a token when it fails
                val code = DiscordTokenReply.errorCode(reply.body)
                Timber.tag(LogTag).w("Discord token exchange refused: HTTP ${reply.code} $code")
                _login.value = DiscordLogin.Failed(messageFor(DiscordOAuthError.of(code), code))
                return
            }
            val token = saveTokens(reply.body)
            // the link is made once the tokens are kept; the name and picture are a nicety, fetched again later if this fails
            runCatching { DiscordProfile.fetch(token) }
                .onSuccess { profile -> context.dataStore.edit { it[DiscordProfileKey] = profile.toJson() } }
                .onFailure { Timber.tag(LogTag).w("Discord profile not read yet (${it.javaClass.simpleName})") }
            _login.value = DiscordLogin.Idle
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Timber.tag(LogTag).w("Discord sign-in: network error (${e.javaClass.simpleName})")
            _login.value = DiscordLogin.Failed("Couldn't reach Discord to finish signing in. Check your connection and try again.")
        } catch (e: Exception) {
            Timber.tag(LogTag).w("Discord sign-in didn't finish (${e.javaClass.simpleName})")
            _login.value = DiscordLogin.Failed("Couldn't finish signing in to Discord. Try again.")
        } finally {
            // a code works once, so the transaction ends either way; its state is remembered to spot a repeat
            context.dataStore.edit {
                it[DiscordLoginStateKey] = DiscordOAuthTransactions.encode(DiscordOAuthTransactions.end(pending(it), accepted.transaction))
                it[DiscordLoginDoneKey] = DiscordOAuthTransactions.encodeCompleted(
                    DiscordOAuthTransactions.remember(DiscordOAuthTransactions.decodeCompleted(it[DiscordLoginDoneKey]), accepted.transaction),
                )
            }
        }
    }

    // what to tell the person for each kind of refusal Discord gives
    private fun messageFor(error: DiscordOAuthError, code: String): String = when (error) {
        DiscordOAuthError.AccessDenied -> "You said no on Discord's page, so REPLAY isn't connected."
        DiscordOAuthError.InvalidScope ->
            "Discord refused REPLAY's Rich Presence permission (invalid_scope). The REPLAY app needs the Discord Social SDK turned on in Discord's Developer Portal."
        DiscordOAuthError.InvalidRedirect -> "Discord doesn't know REPLAY's sign-in address yet (invalid_redirect_uri). It has to be added in Discord's Developer Portal."
        DiscordOAuthError.UnauthorizedClient -> "Discord won't let REPLAY sign in this way (${code.take(30)}). Public Client must be on in Discord's Developer Portal."
        DiscordOAuthError.InvalidGrant -> "Discord didn't accept that sign-in (invalid_grant). Tap Link Discord Account to try again."
        DiscordOAuthError.InvalidRequest -> "Discord refused the sign-in request (invalid_request). Tap Link Discord Account to try again."
        DiscordOAuthError.ServerError -> "Discord had a problem just now. Try again in a moment."
        DiscordOAuthError.Unknown -> "Discord didn't let the sign-in through (${code.take(40)}). Try again."
    }

    private suspend fun endTransactionFor(redirect: Uri) {
        val state = redirect.getQueryParameter("state") ?: return
        context.dataStore.edit { prefs ->
            val list = pending(prefs)
            list.firstOrNull { it.state == state }?.let { t ->
                prefs[DiscordLoginStateKey] = DiscordOAuthTransactions.encode(DiscordOAuthTransactions.end(list, t))
                prefs[DiscordLoginDoneKey] = DiscordOAuthTransactions.encodeCompleted(
                    DiscordOAuthTransactions.remember(DiscordOAuthTransactions.decodeCompleted(prefs[DiscordLoginDoneKey]), t),
                )
            }
        }
    }

    // the waiting transactions; one saved by an older build gets its verifier from the key it used then
    private fun pending(prefs: Preferences): List<DiscordTransaction> {
        val list = DiscordOAuthTransactions.decode(prefs[DiscordLoginStateKey])
        val oldVerifier = prefs[DiscordLoginVerifierKey]
        return if (oldVerifier != null) list.map { if (it.verifier.isEmpty()) it.copy(verifier = oldVerifier) else it } else list
    }

    /**
     * Back in REPLAY without an answer yet: the page shows its button again. The transaction is NOT ended here.
     * Discord's callback can land after REPLAY is in front again (the Discord app or the browser hands it over a moment
     * later), and ending it here is what made those sign-ins fail as "expired". It ends when its callback is handled
     * or after 15 minutes.
     */
    fun cancelWaiting() {
        if (_login.value == DiscordLogin.InBrowser) _login.value = DiscordLogin.Idle
    }

    fun dismissProblem() {
        if (_login.value is DiscordLogin.Failed) _login.value = DiscordLogin.Idle
    }

    /** A token that still works, renewed first when it's about to run out. Null when signed out. */
    suspend fun accessToken(): String? {
        val prefs = context.dataStore.data.first()
        val token = prefs[DiscordAccessTokenKey] ?: return null
        val expiresAt = prefs[DiscordTokenExpiresAtKey] ?: 0L
        if (expiresAt == 0L || System.currentTimeMillis() < expiresAt - RenewEarlyMs) return token
        return renew(token)
    }

    // discord turned the token down so renew it once, and if discord says the login itself is gone because the user removed mochy from their authorised apps then sign out so the page says so
    suspend fun renew(rejected: String): String? = refreshing.withLock {
        val prefs = context.dataStore.data.first()
        val current = prefs[DiscordAccessTokenKey] ?: return@withLock null
        // someone else renewed it while this waited
        if (current != rejected) return@withLock current
        val refreshToken = prefs[DiscordRefreshTokenKey] ?: return@withLock null.also { signOutHere() }
        val reply = try {
            DiscordHttp.postForm(
                "/oauth2/token",
                mapOf(
                    "client_id" to ClientId,
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // offline: keep the old one and try again next time
            return@withLock current
        }
        when {
            reply.ok -> saveTokens(reply.body)
            reply.code in 400..401 -> null.also { signOutHere() }
            else -> current
        }
    }

    /** The name, picture and bio again, for when the page opens: people change them. */
    suspend fun refreshProfile() {
        val token = accessToken() ?: return
        runCatching { DiscordProfile.fetch(token) }
            .onSuccess { profile -> context.dataStore.edit { it[DiscordProfileKey] = profile.toJson() } }
    }

    /** Signs out here and tells Discord to forget both the refresh and access tokens too. */
    suspend fun logOut() {
        val prefs = context.dataStore.data.first()
        val accessToken = prefs[DiscordAccessTokenKey]
        val refreshToken = prefs[DiscordRefreshTokenKey]
        signOutHere()
        if (refreshToken != null) {
            runCatching {
                DiscordHttp.postForm(
                    "/oauth2/token/revoke",
                    mapOf("client_id" to ClientId, "token" to refreshToken, "token_type_hint" to "refresh_token"),
                )
            }
        }
        if (accessToken != null) {
            runCatching {
                DiscordHttp.postForm(
                    "/oauth2/token/revoke",
                    mapOf("client_id" to ClientId, "token" to accessToken, "token_type_hint" to "access_token"),
                )
            }
        }
    }

    // older mochy builds logged in by reading the account's own login token out of a web page, that token can do anything the account can so it's wiped rather than left lying around
    suspend fun forgetOldLogin() {
        val prefs = context.dataStore.data.first()
        if (LegacyKeys.none { prefs.contains(it) }) return
        context.dataStore.edit { stored -> LegacyKeys.forEach { stored.remove(it) } }
    }

    private suspend fun signOutHere() {
        context.dataStore.edit {
            it.remove(DiscordAccessTokenKey)
            it.remove(DiscordRefreshTokenKey)
            it.remove(DiscordTokenExpiresAtKey)
            it.remove(DiscordProfileKey)
        }
    }

    /** Stores what Discord's token endpoint sent and returns the new access token. */
    private suspend fun saveTokens(body: String): String {
        val tokens = DiscordTokenReply.parse(body, System.currentTimeMillis())
        context.dataStore.edit {
            it[DiscordAccessTokenKey] = tokens.access
            tokens.refresh?.let { refresh -> it[DiscordRefreshTokenKey] = refresh }
            it[DiscordTokenExpiresAtKey] = tokens.expiresAt
        }
        return tokens.access
    }

    companion object {
        private const val LogTag = "DiscordAuth"

        val ClientId: String get() = BuildConfig.DISCORD_CLIENT_ID
        val RedirectUri: String get() = DiscordOAuthRequest.redirectUri(ClientId)

        /** renew a little before Discord's deadline, so a long song never meets an expired token */
        private const val RenewEarlyMs = 10 * 60_000L

        private val LegacyKeys: List<Preferences.Key<*>> = listOf(
            "discordToken", "discordUsername", "discordName", "discordAvatar", "discordStatus",
            "discordButton1Text", "discordButton2Text", "discordActivityName",
        ).map { stringPreferencesKey(it) } + listOf(
            "discordInfoDismissed", "discordUseDetails", "discordButton1Visible", "discordButton2Visible",
            "discordAdvancedMode",
        ).map { booleanPreferencesKey(it) }
    }
}

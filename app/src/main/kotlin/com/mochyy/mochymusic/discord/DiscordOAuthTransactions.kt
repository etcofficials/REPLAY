// DiscordOAuthTransactions.kt
// ETC Labs: the bookkeeping behind a Discord sign-in, kept free of Android so it can be tested on its own.

package com.mochyy.mochymusic.discord

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.security.MessageDigest

/** one sign-in started on this phone: the state sent to Discord, its PKCE verifier, and when it began (epoch millis) */
data class DiscordTransaction(val state: String, val verifier: String, val createdAt: Long)

/** why a callback from Discord was or wasn't accepted; the names are what gets logged, never the values */
sealed interface DiscordCallbackCheck {
    /** matches a sign-in this phone started: swap the code for a token with this transaction's verifier */
    data class Accepted(val transaction: DiscordTransaction, val code: String) : DiscordCallbackCheck
    /** the user said no on Discord's page (or Discord sent another error) for a sign-in this phone started */
    data class Denied(val error: String) : DiscordCallbackCheck
    /** the same callback again (an activity recreated, a link opened twice): nothing to do, nothing to show */
    data object Duplicate : DiscordCallbackCheck
    /** no sign-in is waiting on this phone */
    data object TransactionMissing : DiscordCallbackCheck
    /** the sign-in was started too long ago */
    data object Expired : DiscordCallbackCheck
    /** a sign-in is waiting, but this callback's state isn't its */
    data object StateMismatch : DiscordCallbackCheck
    /** the matching sign-in lost its PKCE verifier */
    data object VerifierMissing : DiscordCallbackCheck
    /** the callback carries no state, or neither a code nor an error */
    data object Malformed : DiscordCallbackCheck
}

/**
 * The sign-ins this phone has started and not finished, stored (sealed, in the settings store) as a small JSON list so
 * they survive the browser switch and Android stopping REPLAY in the meantime. Each keeps its own state and verifier,
 * so starting again (or tapping twice) never breaks an earlier page that's still open; the newest few are kept, and
 * each lasts [Ttl]. A transaction ends when its callback is handled, or when it expires — never because REPLAY came
 * back to the front, since Discord's callback can arrive after that. Finished states are remembered as hashes for a
 * while, so a repeated callback is recognised as a duplicate instead of reported as a failure.
 */
object DiscordOAuthTransactions {
    const val Ttl = 15 * 60_000L
    private const val Kept = 3
    private const val CompletedKept = 8
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(raw: String?): List<DiscordTransaction> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.mapNotNull { element ->
                val o = element.jsonObject
                val state = o["s"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                DiscordTransaction(state, o["v"]?.jsonPrimitive?.contentOrNull.orEmpty(), o["t"]?.jsonPrimitive?.longOrNull ?: 0L)
            }
        }.getOrElse { legacy(raw) }
    }

    fun encode(list: List<DiscordTransaction>): String =
        JsonArray(list.map { JsonObject(mapOf("s" to JsonPrimitive(it.state), "v" to JsonPrimitive(it.verifier), "t" to JsonPrimitive(it.createdAt))) }).toString()

    // builds before this file kept one "millis|state" value and the verifier under its own key
    private fun legacy(raw: String): List<DiscordTransaction> {
        val sep = raw.indexOf('|')
        val created = if (sep > 0) raw.substring(0, sep).toLongOrNull() ?: 0L else 0L
        val state = if (sep > 0) raw.substring(sep + 1) else raw
        return if (state.isBlank()) emptyList() else listOf(DiscordTransaction(state, "", created))
    }

    /** a new sign-in joins the list; expired ones and all but the newest few go */
    fun begin(pending: List<DiscordTransaction>, started: DiscordTransaction): List<DiscordTransaction> =
        (live(pending, started.createdAt) + started).takeLast(Kept)

    fun live(pending: List<DiscordTransaction>, now: Long): List<DiscordTransaction> = pending.filterNot { expired(it, now) }

    /** a clock moved back makes the age negative; that's not expiry, only age beyond [Ttl] is */
    fun expired(t: DiscordTransaction, now: Long): Boolean = t.createdAt > 0L && now - t.createdAt > Ttl

    /** the list without [t], once its callback has been handled */
    fun end(pending: List<DiscordTransaction>, t: DiscordTransaction): List<DiscordTransaction> = pending.filterNot { it.state == t.state }

    fun remember(completed: List<String>, t: DiscordTransaction): List<String> = (completed + hash(t.state)).takeLast(CompletedKept)

    fun decodeCompleted(raw: String?): List<String> = raw?.split(',')?.filter { it.isNotBlank() }.orEmpty()

    fun encodeCompleted(list: List<String>): String = list.joinToString(",")

    /** what to do with a callback carrying [state], [code] and [error] (Discord's query parameters, any of them absent) */
    fun check(
        pending: List<DiscordTransaction>,
        completed: List<String>,
        now: Long,
        state: String?,
        code: String?,
        error: String?,
    ): DiscordCallbackCheck {
        if (state.isNullOrEmpty() || (code.isNullOrEmpty() && error.isNullOrEmpty())) return DiscordCallbackCheck.Malformed
        val match = pending.firstOrNull { same(it.state, state) }
        if (match == null) {
            return when {
                hash(state) in completed -> DiscordCallbackCheck.Duplicate
                pending.isEmpty() -> DiscordCallbackCheck.TransactionMissing
                pending.all { expired(it, now) } -> DiscordCallbackCheck.Expired
                else -> DiscordCallbackCheck.StateMismatch
            }
        }
        if (expired(match, now)) return DiscordCallbackCheck.Expired
        if (!error.isNullOrEmpty()) return DiscordCallbackCheck.Denied(error)
        if (match.verifier.isEmpty()) return DiscordCallbackCheck.VerifierMissing
        return DiscordCallbackCheck.Accepted(match, code!!)
    }

    // constant time, so the comparison doesn't hint at how much of a guessed state was right
    private fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    fun hash(state: String): String =
        MessageDigest.getInstance("SHA-256").digest(state.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(32)
}

/** what Discord's token endpoint sent back, read without keeping the raw reply */
data class DiscordTokens(val access: String, val refresh: String?, val expiresAt: Long)

object DiscordTokenReply {
    private val json = Json { ignoreUnknownKeys = true }

    /** the tokens in a successful reply; expiresAt is 0 when Discord gives no lifetime */
    fun parse(body: String, now: Long): DiscordTokens {
        val reply = json.parseToJsonElement(body).jsonObject
        val access = reply["access_token"]?.jsonPrimitive?.contentOrNull ?: error("no access token in Discord's reply")
        val refresh = reply["refresh_token"]?.jsonPrimitive?.contentOrNull
        val expiresIn = reply["expires_in"]?.jsonPrimitive?.longOrNull ?: 0L
        return DiscordTokens(access, refresh, if (expiresIn > 0) now + expiresIn * 1000 else 0L)
    }

    /** the error code in a failed reply (e.g. invalid_grant), safe to log: it never holds a code or token */
    fun errorCode(body: String): String =
        runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: "unknown"
}

/**
 * The authorization request REPLAY sends to Discord, built here (plain Kotlin, unit-tested) so its scopes, encoding and
 * PKCE challenge can be checked exactly. Scopes: Discord's documented default for Social SDK Rich Presence
 * ("openid sdk.social_layer_presence", Client::GetDefaultPresenceScopes) plus "identify", which /users/@me needs for the
 * name and picture REPLAY shows. "sdk.social_layer_presence" is only granted once the Social SDK is enabled for the
 * application in Discord's Developer Portal; until then Discord answers invalid_scope.
 */
object DiscordOAuthRequest {
    const val AuthorizeEndpoint = "https://discord.com/oauth2/authorize"
    val Scopes = listOf("openid", "sdk.social_layer_presence", "identify")

    fun redirectUri(clientId: String) = "discord-$clientId:/authorize/callback"

    /** the full authorize URL; spaces are encoded as %20, never as + */
    fun authorizeUrl(clientId: String, state: String, verifier: String): String = buildString {
        append(AuthorizeEndpoint).append('?')
        append(
            listOf(
                "client_id" to clientId,
                "response_type" to "code",
                "redirect_uri" to redirectUri(clientId),
                "scope" to Scopes.joinToString(" "),
                "state" to state,
                "code_challenge" to challenge(verifier),
                "code_challenge_method" to "S256",
            ).joinToString("&") { (k, v) -> "$k=${encode(v)}" },
        )
    }

    fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** the PKCE S256 challenge (RFC 7636): base64url of the verifier's SHA-256, without padding */
    fun challenge(verifier: String): String = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    // java.util.Base64 needs Android 8 and REPLAY runs on 7, so the URL-safe alphabet is applied here
    private const val Alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private fun base64Url(bytes: ByteArray): String = buildString {
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xff
            val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xff else -1
            val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xff else -1
            append(Alphabet[b0 shr 2])
            append(Alphabet[((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 shr 4 else 0)])
            if (b1 >= 0) append(Alphabet[((b1 and 0x0f) shl 2) or (if (b2 >= 0) b2 shr 6 else 0)])
            if (b2 >= 0) append(Alphabet[b2 and 0x3f])
            i += 3
        }
    }
}

/** what an OAuth error from Discord means, so the page can say what actually went wrong */
enum class DiscordOAuthError {
    /** the person said no on Discord's page */
    AccessDenied,
    /** a requested scope isn't allowed for this application (the Social SDK presence scope needs the Social SDK enabled) */
    InvalidScope,
    /** the redirect isn't registered for this application */
    InvalidRedirect,
    /** the request itself was refused (a missing or malformed parameter) */
    InvalidRequest,
    /** the application may not use this flow (for a phone app: Public Client off) */
    UnauthorizedClient,
    /** the code didn't work in the token exchange (used, expired, or the PKCE verifier didn't match) */
    InvalidGrant,
    /** Discord had a problem on its side */
    ServerError,
    Unknown;

    companion object {
        fun of(code: String?): DiscordOAuthError = when (code?.lowercase()) {
            "access_denied" -> AccessDenied
            "invalid_scope" -> InvalidScope
            "invalid_redirect_uri" -> InvalidRedirect
            "invalid_request" -> InvalidRequest
            "unauthorized_client", "invalid_client" -> UnauthorizedClient
            "invalid_grant" -> InvalidGrant
            "server_error", "temporarily_unavailable" -> ServerError
            else -> Unknown
        }
    }
}

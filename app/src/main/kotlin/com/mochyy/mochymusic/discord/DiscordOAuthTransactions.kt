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

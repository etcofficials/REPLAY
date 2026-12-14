package com.mochyy.mochymusic.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// ETC Labs: the Discord sign-in transaction rules (DiscordOAuthTransactions), including the case behind the
// "That sign-in link had expired" report: REPLAY coming back to the front before Discord's callback arrives.
class DiscordOAuthTransactionsTest {
    private val t0 = 1_765_700_000_000L // a real epoch-millis time
    private val tx = DiscordTransaction(state = "state-abc_123", verifier = "v".repeat(86), createdAt = t0)

    private fun check(
        pending: List<DiscordTransaction>,
        now: Long = t0 + 30_000,
        state: String? = tx.state,
        code: String? = "the-code",
        error: String? = null,
        completed: List<String> = emptyList(),
    ) = DiscordOAuthTransactions.check(pending, completed, now, state, code, error)

    @Test
    fun stateAndVerifierSurviveBeingSavedAndReadBack() {
        // saving and reading back is what a process restart does while the browser is in front
        val saved = DiscordOAuthTransactions.encode(DiscordOAuthTransactions.begin(emptyList(), tx))
        val restored = DiscordOAuthTransactions.decode(saved)
        assertEquals(listOf(tx), restored)
        val outcome = check(restored)
        assertTrue(outcome is DiscordCallbackCheck.Accepted)
        outcome as DiscordCallbackCheck.Accepted
        assertEquals("the same verifier goes to the token exchange", tx.verifier, outcome.transaction.verifier)
        assertEquals("the-code", outcome.code)
    }

    @Test
    fun theStateMustMatchExactly() {
        assertEquals(DiscordCallbackCheck.StateMismatch, check(listOf(tx), state = "state-abc_124"))
        assertEquals(DiscordCallbackCheck.StateMismatch, check(listOf(tx), state = "STATE-ABC_123"))
        assertEquals(DiscordCallbackCheck.StateMismatch, check(listOf(tx), state = tx.state + "x"))
    }

    @Test
    fun expiryCountsMillisecondsAndOnlyAfterFifteenMinutes() {
        assertTrue(check(listOf(tx), now = t0 + 14 * 60_000) is DiscordCallbackCheck.Accepted)
        assertTrue(check(listOf(tx), now = t0 + DiscordOAuthTransactions.Ttl) is DiscordCallbackCheck.Accepted)
        assertEquals(DiscordCallbackCheck.Expired, check(listOf(tx), now = t0 + DiscordOAuthTransactions.Ttl + 1))
        // a clock moved back is not expiry
        assertTrue(check(listOf(tx), now = t0 - 3_600_000) is DiscordCallbackCheck.Accepted)
    }

    @Test
    fun noTransactionIsReportedAsMissingNotExpired() {
        assertEquals(DiscordCallbackCheck.TransactionMissing, check(emptyList()))
    }

    @Test
    fun aLostVerifierIsReportedAsSuch() {
        assertEquals(DiscordCallbackCheck.VerifierMissing, check(listOf(tx.copy(verifier = ""))))
    }

    @Test
    fun incompleteCallbacksAreMalformed() {
        assertEquals(DiscordCallbackCheck.Malformed, check(listOf(tx), state = null))
        assertEquals(DiscordCallbackCheck.Malformed, check(listOf(tx), code = null, error = null))
    }

    @Test
    fun sayingNoOnDiscordIsDenied() {
        assertEquals(DiscordCallbackCheck.Denied("access_denied"), check(listOf(tx), code = null, error = "access_denied"))
    }

    @Test
    fun aRepeatedCallbackIsADuplicateNotAFailure() {
        // the first callback is handled: the transaction ends and its state is remembered
        val completed = DiscordOAuthTransactions.remember(emptyList(), tx)
        val after = DiscordOAuthTransactions.end(listOf(tx), tx)
        // the same callback again (activity recreated, link opened twice) is recognised and ignored
        assertEquals(DiscordCallbackCheck.Duplicate, check(after, completed = completed))
        // and the remembered list survives saving and reading back (process recreation)
        val restored = DiscordOAuthTransactions.decodeCompleted(DiscordOAuthTransactions.encodeCompleted(completed))
        assertEquals(DiscordCallbackCheck.Duplicate, check(after, completed = restored))
    }

    @Test
    fun startingAgainKeepsAnEarlierPageWorking() {
        // tapping Link twice, or starting again while an older Discord page is still open
        val second = DiscordTransaction("second-state", "w".repeat(86), t0 + 5_000)
        val pending = DiscordOAuthTransactions.begin(DiscordOAuthTransactions.begin(emptyList(), tx), second)
        val first = check(pending, state = tx.state)
        assertTrue(first is DiscordCallbackCheck.Accepted && first.transaction.verifier == tx.verifier)
        val latest = check(pending, state = second.state)
        assertTrue(latest is DiscordCallbackCheck.Accepted && latest.transaction.verifier == second.verifier)
    }

    @Test
    fun onlyTheNewestFewAndNoExpiredOnesAreKept() {
        var pending = emptyList<DiscordTransaction>()
        for (i in 0 until 5) pending = DiscordOAuthTransactions.begin(pending, DiscordTransaction("s$i", "v$i", t0 + i))
        assertEquals(listOf("s2", "s3", "s4"), pending.map { it.state })
        val later = DiscordOAuthTransactions.begin(pending, DiscordTransaction("late", "vl", t0 + DiscordOAuthTransactions.Ttl + 10))
        assertEquals(listOf("late"), later.map { it.state })
    }

    @Test
    fun comingBackToReplayDoesNotEndTheTransaction() {
        // the reported bug: REPLAY came to the front (the page's "cancel waiting") before Discord's callback was
        // handled, and the old code deleted the state then. Ending now happens only through end() or expiry, so the
        // callback that lands a moment later still matches
        val pending = DiscordOAuthTransactions.begin(emptyList(), tx)
        val afterResume = DiscordOAuthTransactions.live(pending, t0 + 2_000)
        assertTrue(check(afterResume, now = t0 + 4_000) is DiscordCallbackCheck.Accepted)
    }

    @Test
    fun aStateSavedByTheOlderBuildIsStillRead() {
        val old = DiscordOAuthTransactions.decode("$t0|${tx.state}")
        assertEquals(listOf(DiscordTransaction(tx.state, "", t0)), old)
    }

    @Test
    fun aSuccessfulTokenReplyIsRead() {
        val tokens = DiscordTokenReply.parse("""{"access_token":"a1","refresh_token":"r1","expires_in":604800,"token_type":"Bearer"}""", t0)
        assertEquals("a1", tokens.access)
        assertEquals("r1", tokens.refresh)
        assertEquals(t0 + 604_800_000L, tokens.expiresAt)
        assertEquals("invalid_grant", DiscordTokenReply.errorCode("""{"error":"invalid_grant","error_description":"Invalid \"code\" in request."}"""))
        assertEquals("unknown", DiscordTokenReply.errorCode("<html>"))
    }

    // ---- the authorization request (the invalid_scope report) ----

    private val clientId = "1581739037344014497"
    private fun query(url: String): Map<String, String> =
        url.substringAfter('?').split('&').associate { it.substringBefore('=') to it.substringAfter('=') }

    @Test
    fun theRequestAsksForDiscordsDefaultPresenceScopesPlusIdentify() {
        val q = query(DiscordOAuthRequest.authorizeUrl(clientId, "st", "v".repeat(64)))
        // openid and sdk.social_layer_presence are Discord's documented Social SDK presence scopes; identify reads the profile
        assertEquals("openid%20sdk.social_layer_presence%20identify", q["scope"])
        assertTrue("openid must be there", DiscordOAuthRequest.Scopes.contains("openid"))
        assertEquals("no scope twice", DiscordOAuthRequest.Scopes.size, DiscordOAuthRequest.Scopes.toSet().size)
    }

    @Test
    fun spacesAreEncodedAsPercent20NotPlus() {
        val url = DiscordOAuthRequest.authorizeUrl(clientId, "st", "v".repeat(64))
        assertTrue(url, !url.contains('+'))
        assertTrue(url, !url.contains(' '))
        assertEquals("a%20b", DiscordOAuthRequest.encode("a b"))
    }

    @Test
    fun theRedirectIsTheRegisteredOneExactly() {
        assertEquals("discord-1581739037344014497:/authorize/callback", DiscordOAuthRequest.redirectUri(clientId))
        val q = query(DiscordOAuthRequest.authorizeUrl(clientId, "st", "v".repeat(64)))
        assertEquals("discord-1581739037344014497%3A%2Fauthorize%2Fcallback", q["redirect_uri"])
        assertEquals(clientId, q["client_id"])
        assertEquals("code", q["response_type"])
        assertTrue(DiscordOAuthRequest.authorizeUrl(clientId, "st", "v").startsWith("https://discord.com/oauth2/authorize?"))
    }

    @Test
    fun pkceUsesS256AndNeverSendsTheVerifier() {
        // RFC 7636 appendix B's own example
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", DiscordOAuthRequest.challenge(verifier))
        val url = DiscordOAuthRequest.authorizeUrl(clientId, "the-state", verifier)
        val q = query(url)
        assertEquals("S256", q["code_challenge_method"])
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", q["code_challenge"])
        assertEquals("the-state", q["state"])
        assertTrue("the verifier stays on the phone", !url.contains(verifier))
    }

    @Test
    fun discordsErrorsAreToldApart() {
        assertEquals(DiscordOAuthError.InvalidScope, DiscordOAuthError.of("invalid_scope"))
        assertEquals(DiscordOAuthError.AccessDenied, DiscordOAuthError.of("access_denied"))
        assertEquals(DiscordOAuthError.InvalidRedirect, DiscordOAuthError.of("invalid_redirect_uri"))
        assertEquals(DiscordOAuthError.InvalidGrant, DiscordOAuthError.of("invalid_grant"))
        assertEquals(DiscordOAuthError.UnauthorizedClient, DiscordOAuthError.of("unauthorized_client"))
        assertEquals(DiscordOAuthError.Unknown, DiscordOAuthError.of("something_new"))
        assertEquals(DiscordOAuthError.Unknown, DiscordOAuthError.of(null))
        // an invalid_scope callback is a denial for a sign-in this phone started, not an expiry or a mismatch
        assertEquals(DiscordCallbackCheck.Denied("invalid_scope"), check(listOf(tx), code = null, error = "invalid_scope"))
    }
}


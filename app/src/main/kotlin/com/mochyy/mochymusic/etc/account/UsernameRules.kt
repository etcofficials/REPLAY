// UsernameRules.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.account

/** what's wrong with a username, if anything */
enum class UsernameProblem { TooShort, TooLong, BadCharacters, BadEdges, Reserved }

/**
 * REPLAY usernames, the same rules on the phone and in REPLAY Cloud (supabase/migrations/…_etc_account.sql repeats them):
 * 3 to 20 characters, letters, digits, underscores and full stops, not starting or ending with a full stop, no two
 * full stops together, and not one of the names kept back for REPLAY itself. Case doesn't make a name different:
 * "Kurox" and "kurox" are the same name.
 */
object UsernameRules {
    const val MinLength = 3
    const val MaxLength = 20

    private val allowed = Regex("^[A-Za-z0-9._]+$")
    private val reserved = setOf(
        // "etcofficials" was here; ETC Labs asked for it to be registrable as its own account (…_etc_unreserve_etcofficials.sql)
        "replay", "etc", "etclabs", "etc_labs", "admin", "administrator", "root", "support", "help",
        "system", "moderator", "official", "null", "undefined", "me", "you", "settings", "account",
    )

    fun normalise(raw: String): String = raw.trim()

    /** the name as REPLAY Cloud compares it */
    fun key(raw: String): String = normalise(raw).lowercase()

    fun check(raw: String): UsernameProblem? {
        val name = normalise(raw)
        return when {
            name.length < MinLength -> UsernameProblem.TooShort
            name.length > MaxLength -> UsernameProblem.TooLong
            !allowed.matches(name) -> UsernameProblem.BadCharacters
            name.startsWith('.') || name.endsWith('.') || name.contains("..") -> UsernameProblem.BadEdges
            key(name) in reserved -> UsernameProblem.Reserved
            else -> null
        }
    }
}

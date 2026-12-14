// SessionCoherence.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

/** the writing system a song's title and artists are in: a strong, honest hint of its language family */
enum class Script { Latin, Devanagari, Gurmukhi, Gujarati, Bengali, Oriya, Tamil, Telugu, Kannada, Malayalam, Arabic, Hangul, Japanese, Han, Cyrillic, Thai, Other, None }

/**
 * Keeps autoplay with the session (REPLAY bug: a Punjabi session turning Tamil, phonk turning into Hindi sad songs).
 *
 * Only facts the catalogue gives are used: the artists and the script of the title and artist names. No mood, BPM
 * or language is guessed. A candidate fits the session when:
 * - its metadata is complete (a title and at least one artist; otherwise it's never queued automatically), and
 * - it shares an artist with the songs the person chose this session, or its script doesn't conflict with the
 *   session's (a Tamil-script song in a Gurmukhi or Devanagari session conflicts; a Latin title never conflicts,
 *   since many Punjabi and Hindi songs are written in Latin letters).
 * The session's script is the one most of the person's own picks are in, recent picks counting more, so a deliberate
 * change of direction (picking phonk after twenty Punjabi songs) takes over within a few picks.
 */
object SessionCoherence {
    /** the script of [text]: its main non-Latin script when it has one, Latin when only Latin letters, None when no letters */
    fun scriptOf(text: String): Script {
        val counts = HashMap<Script, Int>()
        for (ch in text) {
            if (!ch.isLetter()) continue
            val s = scriptOfChar(ch)
            counts[s] = (counts[s] ?: 0) + 1
        }
        if (counts.isEmpty()) return Script.None
        val nonLatin = counts.filterKeys { it != Script.Latin }
        return nonLatin.maxByOrNull { it.value }?.key ?: Script.Latin
    }

    private fun scriptOfChar(ch: Char): Script = when (Character.UnicodeBlock.of(ch)) {
        Character.UnicodeBlock.BASIC_LATIN, Character.UnicodeBlock.LATIN_1_SUPPLEMENT,
        Character.UnicodeBlock.LATIN_EXTENDED_A, Character.UnicodeBlock.LATIN_EXTENDED_B,
        Character.UnicodeBlock.LATIN_EXTENDED_ADDITIONAL -> Script.Latin
        Character.UnicodeBlock.DEVANAGARI -> Script.Devanagari
        Character.UnicodeBlock.GURMUKHI -> Script.Gurmukhi
        Character.UnicodeBlock.GUJARATI -> Script.Gujarati
        Character.UnicodeBlock.BENGALI -> Script.Bengali
        Character.UnicodeBlock.ORIYA -> Script.Oriya
        Character.UnicodeBlock.TAMIL -> Script.Tamil
        Character.UnicodeBlock.TELUGU -> Script.Telugu
        Character.UnicodeBlock.KANNADA -> Script.Kannada
        Character.UnicodeBlock.MALAYALAM -> Script.Malayalam
        Character.UnicodeBlock.ARABIC -> Script.Arabic
        Character.UnicodeBlock.HANGUL_SYLLABLES, Character.UnicodeBlock.HANGUL_JAMO -> Script.Hangul
        Character.UnicodeBlock.HIRAGANA, Character.UnicodeBlock.KATAKANA -> Script.Japanese
        Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS -> Script.Han
        Character.UnicodeBlock.CYRILLIC -> Script.Cyrillic
        Character.UnicodeBlock.THAI -> Script.Thai
        else -> Script.Other
    }

    fun scriptOf(track: TrackSignal): Script = scriptOf(track.title + " " + track.artists.joinToString(" "))

    /**
     * The non-Latin script the session is in, when the person's picks clearly are (at least 60% of the weight, newest
     * picks weighing most); null when the picks are mixed, Latin, or there are none.
     */
    fun sessionScript(anchors: List<TrackSignal>): Script? {
        if (anchors.isEmpty()) return null
        val weights = HashMap<Script, Double>()
        var total = 0.0
        anchors.forEachIndexed { i, a ->
            // the newest pick counts most: a change of direction leads after a few picks
            val w = 1.0 + i.toDouble() / anchors.size * 2.0
            val s = scriptOf(a)
            if (s == Script.None) return@forEachIndexed
            weights[s] = (weights[s] ?: 0.0) + w
            total += w
        }
        if (total == 0.0) return null
        val (top, w) = weights.maxByOrNull { it.value } ?: return null
        return top.takeIf { it != Script.Latin && it != Script.Other && w / total >= 0.6 }
    }

    /** whether [candidate] may be queued automatically in a session in [sessionScript] with [sessionArtists] */
    fun fits(candidate: TrackSignal, sessionScript: Script?, sessionArtists: Set<String>): Boolean {
        if (candidate.title.isBlank() || candidate.artistKeys.isEmpty()) return false
        if (candidate.artistKeys.any { it in sessionArtists }) return true
        val session = sessionScript ?: return true
        val script = scriptOf(candidate)
        return script == session || script == Script.Latin || script == Script.None
    }
}

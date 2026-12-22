// Lexicon.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

/**
 * What a song's own title says about its language, without asking anyone:
 * - [script]: the writing system (Gurmukhi is Punjabi, Devanagari Hindi, and so on), which is certain;
 * - [tagged]: a language written into the title ("Punjabi Song", "(Haryanvi)"), nearly certain;
 * - [guess]: Romanized Hindi and Punjabi words ("tenu", "kudi", "jatt" are Punjabi; "hai", "mujhe", "kyun" Hindi) and
 *   plain English, a weak hint used only when JioSaavn has no answer and never on its own to fill a language mix.
 */
object Lexicon {
    fun script(text: String): String? {
        val counts = HashMap<String, Int>()
        for (ch in text) {
            val lang = when (ch.code) {
                in 0x0A00..0x0A7F -> "punjabi"
                in 0x0900..0x097F -> "hindi"
                in 0x0980..0x09FF -> "bengali"
                in 0x0A80..0x0AFF -> "gujarati"
                in 0x0B80..0x0BFF -> "tamil"
                in 0x0C00..0x0C7F -> "telugu"
                in 0x0C80..0x0CFF -> "kannada"
                in 0x0D00..0x0D7F -> "malayalam"
                in 0x0600..0x06FF -> "urdu"
                in 0xAC00..0xD7AF, in 0x1100..0x11FF -> "korean"
                in 0x3040..0x30FF -> "japanese"
                else -> null
            } ?: continue
            counts[lang] = (counts[lang] ?: 0) + 1
        }
        return counts.maxByOrNull { it.value }?.takeIf { it.value >= 2 }?.key
    }

    private val tags = listOf(
        "punjabi" to "punjabi", "haryanvi" to "haryanvi", "bhojpuri" to "bhojpuri", "marathi" to "marathi",
        "gujarati" to "gujarati", "tamil" to "tamil", "telugu" to "telugu", "bengali" to "bengali", "rajasthani" to "rajasthani",
    )

    fun tagged(title: String): String? {
        val t = title.lowercase()
        return tags.firstOrNull { (word, _) -> Regex("\\b$word\\b").containsMatchIn(t) }?.second
    }

    private val punjabi = setOf(
        "tenu", "mainu", "tainu", "sanu", "tuhanu", "kudi", "kudiye", "kuddi", "jatt", "jatti", "jattan", "jattiye", "munda",
        "mundeya", "gabru", "pind", "naal", "vich", "kithe", "kithon", "hun", "hunn", "sohniye", "sohneya", "mitran", "mittran",
        "kehnda", "kehndi", "jaandi", "jaanda", "aundi", "aunda", "hoya", "hoyi", "nachdi", "nachda", "lagdi", "lagda",
        "rakhdi", "dekhdi", "karda", "kardi", "gaddi", "yaaran", "mittra", "akhan", "ankhan", "jinde", "kalli", "sardar",
        "bebe", "bapu", "putt", "chann", "mutiyaar", "patola", "tutt", "dass", "raani", "challa", "lehnga", "jutti", "parande",
    )
    private val hindi = setOf(
        "hai", "hain", "hoon", "tum", "tumhe", "tumse", "tumko", "hum", "humko", "humse", "kya", "kyun", "kyon", "nahi", "nahin",
        "mujhe", "mujhko", "mujhse", "tujhe", "tujhko", "tujhse", "zindagi", "kabhi", "kahin", "yeh", "woh", "koi", "aaj",
        "chahat", "chaahat", "dilbar", "saathiya", "sanam", "hota", "hoti", "karta", "karti", "jaata", "jaati", "rahe",
        "raha", "rahi", "gaya", "gayi", "humsafar", "mohabbat", "bewafa", "pehli", "pehla", "kaise", "jaise", "waisa", "sapna",
        "aankhein", "tujh", "mujh", "hamari", "tumhari", "apna", "apni", "dobara", "phir", "tanha", "judaai",
    )
    private val english = setOf(
        "the", "you", "love", "me", "my", "your", "night", "baby", "girl", "heart", "feel", "time", "know", "dont", "don't",
        "never", "we", "in", "on", "of", "to", "and", "with", "it", "is", "be", "all", "like", "need", "want", "what", "so",
        "for", "this", "that", "up", "yeah", "oh", "go", "i", "im", "i'm", "are", "was", "she", "he", "they", "away", "down",
        "home", "way", "life", "world", "tonight", "alone", "without", "forever", "dream", "dreams", "summer", "lights",
    )

    /** a weak guess from Romanized words; null unless the title leans clearly one way */
    fun guess(title: String): String? {
        script(title)?.let { return it }
        tagged(title)?.let { return it }
        val words = Regex("[a-z']+").findAll(base(title)).map { it.value }.toList()
        if (words.isEmpty()) return null
        val p = words.count { it in punjabi }
        val h = words.count { it in hindi }
        val e = words.count { it in english }
        return when {
            p > 0 && p > h -> "punjabi"
            h > 0 && h > p -> "hindi"
            e >= 2 && p == 0 && h == 0 && e * 2 >= words.size -> "english"
            else -> null
        }
    }

    // every bracket escaped: Android's regular expressions (ICU) reject a bare "]" or "}" that Java accepts
    private val noise = Regex("\\(.*?\\)|\\[.*?\\]|\\{.*?\\}|\\b(official|video|audio|lyrics?|lyrical|full song|hd|4k|visualizer)\\b")

    /**
     * The song's own name from a title, for comparing and guessing: brackets, "ft." parts and video words taken off,
     * film and cast credits after "|" dropped, and the artist's name dropped from either side of a " - " ("Shubh -
     * Supreme" and "We Rollin - Shubh" give "supreme" and "we rollin" when [artists] has Shubh).
     */
    fun base(title: String, artists: List<String> = emptyList()): String {
        val t = title.lowercase().replace(noise, " ").substringBefore(" ft.").substringBefore(" feat.").substringBefore(" | ")
        val parts = t.split(" - ", " – ").map(::clean).filter { it.isNotEmpty() }
        if (parts.size < 2) return clean(t)
        val names = artists.map(::clean).filter { it.length >= 2 }
        fun isArtist(part: String) = names.any { n -> part == n || part.contains(n) || n.contains(part) }
        return parts.firstOrNull { !isArtist(it) } ?: parts.first()
    }

    private fun clean(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}' ]"), " ").replace(Regex("\\s+"), " ").trim()
}

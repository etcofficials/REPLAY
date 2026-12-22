package com.etclabs.replay.intel

import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// REPLAY 2.0 recommendation rules, shared by Android and Windows: tested with several listening profiles against a
// fake catalogue whose artists are labelled by language (no network)
class MixEngineTest {
    private val now = 1_800_000_000_000L
    private val day = LocalDate.of(2026, 12, 17)

    // a catalogue of 40 artists per language, 12 songs each; a radio returns songs from the seed's language (mostly)
    // plus some from other languages, like the real catalogue drifting
    private val langs = listOf("punjabi", "hindi", "english")
    private val artistLang = langs.flatMap { l -> (1..40).map { "$l artist $it" to l } }.toMap()
    // ids shaped like the catalogue's (11 characters), so they pass the playable check
    private fun song(lang: String, a: Int, n: Int) = Track("${lang.take(1)}${a.toString().padStart(3, '0')}x${n.toString().padStart(3, '0')}zzz", "${lang.take(3)} song $a.$n", listOf("$lang artist $a"), 200)
    private fun isLang(t: Track, lang: String) = artistLang[t.artistKey] == lang
    private val all = langs.flatMap { l -> (1..40).flatMap { a -> (1..12).map { n -> song(l, a, n) } } }

    private inner class FakeCatalogue : Catalogue {
        override suspend fun radio(seed: Track): List<Track> {
            val lang = artistLang[seed.artistKey] ?: "english"
            val same = all.filter { isLang(it, lang) }.shuffled(kotlin.random.Random(seed.id.hashCode())).take(40)
            val drift = all.filter { !isLang(it, lang) }.shuffled(kotlin.random.Random(seed.id.hashCode() + 1)).take(15)
            return same + drift
        }
        override suspend fun playlistSongs(query: String, playlists: Int): List<Track> {
            val lang = langs.firstOrNull { query.contains(it) }
            // a mood playlist in a language is mostly that language, with a few others mixed in
            val base = if (lang != null) all.filter { isLang(it, lang) } else all
            return base.shuffled(kotlin.random.Random(query.hashCode())).take(60) + all.shuffled(kotlin.random.Random(query.hashCode() + 7)).take(10)
        }
    }

    private class MemStore : LanguageStore {
        val m = HashMap<String, String>()
        override fun all() = m
        override fun put(artistKey: String, language: String) { m[artistKey] = language }
    }

    private fun languagesFor(): Languages = Languages(MemStore()) { query ->
        val artist = artistLang.keys.firstOrNull { query.endsWith(it) } ?: return@Languages null
        """{"results":[{"language":"${artistLang[artist]}","more_info":{"artistMap":{"primary_artists":[{"name":"$artist"}]}}}]}"""
    }

    /** someone who listened mostly to [main], some [second], over the last weeks */
    private fun profile(main: String, second: String?, listens: Int = 400, languages: Languages): Taste {
        val history = ArrayList<Listen>()
        repeat(listens) { i ->
            val lang = if (second != null && i % 4 == 0) second else main
            val t = song(lang, 1 + i % 12, 1 + i % 6)
            history += Listen(t, now - (i % 60) * Taste.DayMs, 180_000)
        }
        runBlocking { languages.resolve(history.map { it.track.title to it.track.artists.first() }, budgetMs = 10_000, maxLookups = 100) }
        return Taste.build(history, liked = emptyList(), languageOf = { languages.of(it) }, now = now)
    }

    private fun langOf(t: Track) = artistLang[t.artistKey]

    @Test
    fun punjabiListenerGetsAPunjabiMixThatStaysPunjabi() = runBlocking {
        val l = languagesFor()
        val taste = profile("punjabi", "hindi", languages = l)
        val engine = MixEngine(FakeCatalogue(), l)
        val plans = engine.plan(taste)
        assertEquals(9, plans.size, "Super Mix plus eight")
        assertEquals("super", plans.first().id)
        assertEquals("Punjabi Mix", plans[1].title, "the main language comes first")
        val punjabi = engine.make(plans.first { it.id == "lang:punjabi" }, taste, "acct", day)
        assertTrue(punjabi.tracks.size >= 45, "about 50 songs, got ${punjabi.tracks.size}")
        assertTrue(punjabi.tracks.all { langOf(it) == "punjabi" }, "never a Hindi or English song in the Punjabi Mix")
        val hindi = engine.make(plans.first { it.id == "lang:hindi" }, taste, "acct", day)
        assertTrue(hindi.tracks.all { langOf(it) == "hindi" })
    }

    @Test
    fun everyMixKeepsTheRules() = runBlocking {
        val l = languagesFor()
        val taste = profile("hindi", "english", languages = l)
        val engine = MixEngine(FakeCatalogue(), l)
        val mixes = engine.plan(taste).map { engine.make(it, taste, "acct", day) }
        mixes.forEach { m ->
            assertEquals(m.tracks.size, m.tracks.map { it.id }.toSet().size, "${m.plan.title}: each song once")
            assertTrue(m.tracks.groupBy { it.artistKey }.values.all { it.size <= MixEngine.PerArtist }, "${m.plan.title}: at most three per artist")
            assertTrue(m.tracks.size <= MixEngine.Target)
        }
        // mood mixes stay in the person's languages
        mixes.filter { it.plan.theme is MixTheme.MoodOf }.forEach { m ->
            assertTrue(m.tracks.all { langOf(it) in setOf("hindi", "english") }, "${m.plan.title} stays in Hindi and English")
        }
        // the mixes are really different from each other
        val ids = mixes.map { it.tracks.map(Track::id).toSet() }
        for (i in ids.indices) for (j in i + 1 until ids.size) {
            if (ids[i].isEmpty() || ids[j].isEmpty()) continue
            val overlap = (ids[i] intersect ids[j]).size.toDouble() / minOf(ids[i].size, ids[j].size)
            assertTrue(overlap < 0.7, "${mixes[i].plan.title} and ${mixes[j].plan.title} overlap ${(overlap * 100).toInt()}%")
        }
    }

    @Test
    fun superMixHoldsEveryLanguageThePersonPlays() = runBlocking {
        val l = languagesFor()
        val taste = profile("punjabi", "english", languages = l)
        val engine = MixEngine(FakeCatalogue(), l)
        val mix = engine.make(engine.plan(taste).first(), taste, "acct", day)
        val byLang = mix.tracks.groupBy { langOf(it) }
        assertTrue((byLang["punjabi"]?.size ?: 0) > (byLang["english"]?.size ?: 0), "more of the main language")
        assertTrue((byLang["english"]?.size ?: 0) > 0, "the second language too")
        assertTrue(byLang["hindi"].isNullOrEmpty(), "not a language this person doesn't play")
    }

    @Test
    fun sameDaySameMixOnEveryDeviceAndADifferentMixTomorrow() = runBlocking {
        val l = languagesFor()
        val taste = profile("english", null, languages = l)
        val engine = MixEngine(FakeCatalogue(), l)
        val plan = engine.plan(taste).first { it.id == "lang:english" }
        val phone = engine.make(plan, taste, "acct", day)
        val pc = engine.make(plan, taste, "acct", day)
        assertEquals(phone.tracks.map { it.id }, pc.tracks.map { it.id }, "the same mix on Android and Windows")
        val tomorrow = engine.make(plan, taste, "acct", day.plusDays(1), previous = phone.tracks.map { it.id })
        val repeated = tomorrow.tracks.count { t -> phone.tracks.any { it.id == t.id } }
        assertTrue(repeated <= MixEngine.Target / 3, "at most a third come back the next day, got $repeated")
        assertTrue(tomorrow.tracks.size >= 40, "still a full mix")
    }

    @Test
    fun forgottenGemsAreOldFavouritesNotRecentOrSkippedOnes() {
        val l = languagesFor()
        val old = song("hindi", 30, 1)
        val recent = song("hindi", 31, 1)
        val skipped = song("hindi", 32, 1)
        val history = buildList {
            repeat(5) { add(Listen(old, now - 200 * Taste.DayMs, 200_000)) }
            repeat(5) { add(Listen(recent, now - 2 * Taste.DayMs, 200_000)) }
            repeat(5) { add(Listen(skipped, now - 200 * Taste.DayMs, 5_000)) }
            repeat(30) { add(Listen(song("hindi", 1, it % 6 + 1), now - it * Taste.DayMs, 200_000)) }
        }
        val taste = Taste.build(history, emptyList(), languageOf = { null }, now = now)
        val gems = MixEngine(FakeCatalogue(), l).forgottenGems(taste, "acct", day)
        assertTrue(gems.any { it.track.id == old.id }, "an old favourite comes back")
        assertFalse(gems.any { it.track.id == recent.id }, "not one played this week")
        assertFalse(gems.any { it.track.id == skipped.id }, "never a skipped one")
        assertTrue(gems.all { it.line.isNotBlank() })
    }

    @Test
    fun aNewListenerGetsHonestStarterMixesInTheirChosenLanguage() = runBlocking {
        val l = languagesFor()
        val taste = Taste.build(emptyList(), emptyList(), languageOf = { null }, now = now, hints = listOf("punjabi"))
        assertTrue(taste.isNew)
        val engine = MixEngine(FakeCatalogue(), l)
        val plans = engine.plan(taste)
        assertTrue(plans.all { it.starter }, "marked as starter mixes")
        val superMix = engine.make(plans.first(), taste, "new", day)
        assertTrue(superMix.tracks.isNotEmpty(), "something to start with")
        assertTrue(superMix.tracks.all { langOf(it) == "punjabi" }, "in the language they chose")
    }

    @Test
    fun aDislikedSongOrSkippedArtistNeverAppears() = runBlocking {
        val l = languagesFor()
        val base = profile("punjabi", null, languages = l)
        val engine = MixEngine(FakeCatalogue(), l)
        val plan = engine.plan(base).first { it.id == "lang:punjabi" }
        val first = engine.make(plan, base, "acct", day).tracks.first()
        val history = (1..400).map { i -> Listen(song("punjabi", 1 + i % 12, 1 + i % 6), now - (i % 60) * Taste.DayMs, 180_000) } +
            (1..6).map { Listen(Track("x$it", "skip $it", listOf("punjabi artist 20"), 200), now - it * Taste.DayMs, 4_000) }
        val taste = Taste.build(history, emptyList(), dislikedIds = setOf(first.id), languageOf = { l.of(it) }, now = now)
        val mix = engine.make(plan, taste, "acct", day).tracks
        assertFalse(mix.any { it.id == first.id }, "the disliked song is gone")
        assertFalse(mix.any { it.artistKey == "punjabi artist 20" }, "the skipped artist is gone")
    }

    @Test
    fun aFunkListenerGetsAFunkMixOfFunk() = runBlocking {
        val l = languagesFor()
        val funk = (1..10).map { a -> Track("f${a.toString().padStart(3, '0')}x001zzz", "MONTAGEM $a phonk", listOf("funk artist $a"), 150) }
        val history = (1..400).map { i -> Listen(if (i % 3 == 0) funk[i % 10] else song("punjabi", 1 + i % 12, 1 + i % 6), now - (i % 60) * Taste.DayMs, 180_000) }
        runBlocking { l.learn(history.map { it.track }, 10_000, 200) }
        val taste = Taste.build(history, emptyList(), languageOf = { l.of(it) }, now = now)
        val catalogue = object : Catalogue {
            // a few unrelated songs, each by a different artist, like the strays in real genre playlists
            val strays = (20..24).map { song("english", it, 1) }
            val more = (11..80).map { a -> Track("f${a.toString().padStart(3, '0')}x002zzz", "Funk track $a", listOf("funk artist $a"), 150) }
            override suspend fun radio(seed: Track) = if (seed.artistKey.startsWith("funk")) more.shuffled(kotlin.random.Random(seed.id.hashCode())).take(30) + strays else FakeCatalogue().radio(seed)
            override suspend fun playlistSongs(query: String, playlists: Int) = if (query.contains("funk")) more.take(60) + strays else FakeCatalogue().playlistSongs(query, playlists)
        }
        val engine = MixEngine(catalogue, l)
        val plan = engine.plan(taste)
        assertEquals(9, plan.size)
        val funkPlan = plan.firstOrNull { it.theme == MixTheme.GenreOf(Genre.Funk) }
        assertTrue(funkPlan != null, "a Funk Mix for someone who plays funk: ${plan.map { it.title }}")
        val mix = engine.make(funkPlan!!, taste, "acct", day)
        assertTrue(mix.tracks.size >= 45, "a full Funk Mix, got ${mix.tracks.size}")
        assertTrue(mix.tracks.all { it.artistKey.startsWith("funk") }, "only funk in the Funk Mix: ${mix.tracks.filter { !it.artistKey.startsWith("funk") }.map { it.title + "/" + it.artistKey }}")
    }

    @Test
    fun aSongsRadioKeepsToItsLanguageWithoutRepeats() = runBlocking {
        val l = languagesFor()
        val taste = profile("punjabi", "hindi", languages = l)
        val seed = song("punjabi", 3, 2)
        val radio = SongRadio(FakeCatalogue(), l).build(seed, taste)
        assertTrue(radio.size >= 30, "a real radio, got ${radio.size}")
        assertTrue(radio.none { it.id == seed.id }, "the picked song isn't repeated")
        assertTrue(radio.all { isLang(it, "punjabi") }, "a Punjabi song's radio stays Punjabi")
        assertEquals(radio.size, radio.map { it.id }.toSet().size, "each song once")
        assertTrue(radio.zipWithNext().none { (a, b) -> a.artistKey == b.artistKey }, "never one artist twice in a row")
    }

    @Test
    fun romanizedTitlesAndScriptsTellPunjabiFromHindi() {
        assertEquals("punjabi", Lexicon.script("ਤੇਰੇ ਬਿਨਾ"))
        assertEquals("hindi", Lexicon.script("तेरे बिना"))
        assertEquals("punjabi", Lexicon.guess("Tenu Vekh Ke Kudi"))
        assertEquals("hindi", Lexicon.guess("Tum Hi Ho Mujhe"))
        assertEquals("punjabi", Lexicon.tagged("Lehanga (Punjabi Song)"))
        assertEquals(Lexicon.base("Kesariya (Official Video) | Arijit"), Lexicon.base("Kesariya [Lyrics]"))
        assertEquals("supreme", Lexicon.base("Shubh - Supreme (Official Music Video)", listOf("SHUBH")))
        assertEquals("we rollin", Lexicon.base("We Rollin (Official Video) - Shubh | Rubbal GTR", listOf("Shubh")))
        assertTrue(Languages.isLabel("T-Series") && Languages.isLabel("Zee Music Company") && !Languages.isLabel("Diljit Dosanjh"))
        assertFalse(MixEngine.playable(Track("abcdefghijk", "Arijit Singh Jukebox", listOf("x"), 3600)), "a jukebox isn't a song")
        assertTrue(MixEngine.playable(Track("abcdefghijk", "Kesariya", listOf("Arijit Singh"), 268)))
    }

    @Test
    fun languagesReadJioSaavnAndOnlyClashWhenBothAreKnown() {
        val json = """{"results":[{"language":"punjabi","more_info":{"artistMap":{"primary_artists":[{"name":"AP Dhillon"}]}}}]}"""
        assertEquals("punjabi", Languages.languageFrom(json, "AP Dhillon"))
        assertNull(Languages.normalize("unknown"))
        assertTrue(Languages.fits(null, "punjabi"))
        assertFalse(Languages.fits("hindi", "punjabi"))
        assertEquals("punjabi", Languages.sessionLanguage(listOf("hindi", "punjabi", "punjabi", "punjabi")))
        assertNull(Languages.sessionLanguage(listOf("punjabi", "hindi", "punjabi", "hindi")), "an even mix has no one language")
    }
}

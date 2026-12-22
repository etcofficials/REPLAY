package com.etclabs.replay.desktop

import com.etclabs.replay.desktop.data.MixBook
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.media.Search
import com.etclabs.replay.desktop.media.Tools
import com.etclabs.replay.intel.KeyValueStore
import com.etclabs.replay.intel.Lexicon
import com.etclabs.replay.intel.Listen
import com.etclabs.replay.intel.Mix
import com.etclabs.replay.intel.MixEngine
import com.etclabs.replay.intel.MixLibrary
import com.etclabs.replay.intel.MixTheme
import com.etclabs.replay.intel.Profile
import com.etclabs.replay.intel.Taste
import com.etclabs.replay.intel.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// REPLAY 2.0 recommendation checks against the real catalogue (REPLAY_LIVE=1 only). Listening profiles are made from the
// catalogue's own popular playlists for a language (found by a search, never a list of songs written here), plus this
// PC's real synced library. Every number in the report comes from the run; nothing is written in by hand.
class LiveRecommendationTest {
    private val live = System.getenv("REPLAY_LIVE") == "1"
    private val report = StringBuilder()
    private val out = File("G:/ETC-Music/build-output/testing-2.0/recommendation-report.md")

    private fun log(s: String) { println("LIVE> $s"); report.appendLine(s) }

    private class MemoryStore : KeyValueStore {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun put(values: Map<String, String?>) = values.forEach { (k, v) -> if (v == null) m.remove(k) else m[k] = v }
    }

    private val now = System.currentTimeMillis()

    /** a listener who played the songs of the catalogue's playlists for [queries] (with [weights]) over two months */
    private suspend fun syntheticProfile(queries: List<String>, weights: List<Int>): Profile {
        val catalogue = MixBook.DesktopCatalogue()
        val history = ArrayList<Listen>()
        queries.forEachIndexed { qi, q ->
            val songs = catalogue.playlistSongs(q, 1).filter { MixEngine.playable(it) }.take(40)
            log("  profile source \"$q\": ${songs.size} songs")
            songs.forEachIndexed { i, t ->
                repeat(weights[qi]) { k -> history += Listen(t, now - ((i * 3 + k * 7) % 60) * Taste.DayMs - k * 3_600_000L, 200_000) }
            }
        }
        // a few skips, so skipping is part of the profile too
        history.takeLast(4).forEach { history += Listen(it.track, now - Taste.DayMs, 5_000) }
        return Profile(history, liked = history.map { it.track }.distinctBy { it.id }.filterIndexed { i, _ -> i % 5 == 0 })
    }

    private fun libraryFor(name: String, profile: suspend () -> Profile) = MixLibrary(
        catalogue = MixBook.DesktopCatalogue(),
        languages = MixBook.languages,
        store = MemoryStore(),
        profile = profile,
        account = { "live-test-$name" },
    )

    /** checks one listener's nine mixes and returns the problems found */
    private suspend fun check(name: String, lib: MixLibrary, expectLangs: Set<String>?): List<String> {
        val problems = ArrayList<String>()
        val t0 = System.currentTimeMillis()
        val taste = lib.taste()
        log("  taste: languages ${taste.languageShare.mapValues { (it.value * 100).toInt() }}%, genres ${taste.genreShare.filterValues { it >= 0.06 }.mapValues { (it.value * 100).toInt() }}%, new=${taste.isNew}")
        val mixes = lib.mixes(refresh = true, parallel = 2)
        log("  built ${mixes.size} mixes in ${(System.currentTimeMillis() - t0) / 1000} s")
        if (mixes.size != 9) problems += "$name: ${mixes.size} mixes, not 9"
        val langs = MixBook.languages
        for (m in mixes) {
            val byLang = m.tracks.groupingBy { langs.of(it) ?: "unknown" }.eachCount()
            val dupKeys = m.tracks.size - m.tracks.map { MixEngine.songKey(it) }.toSet().size
            val perArtist = m.tracks.groupBy { it.artistKey }.values.maxOfOrNull { it.size } ?: 0
            log("  - ${m.plan.title}: ${m.tracks.size} songs, languages $byLang, max/artist $perArtist, e.g. ${m.tracks.take(3).joinToString { it.title + " – " + it.artists.firstOrNull() }}")
            if (m.tracks.size < MixEngine.Target) problems += "$name ${m.plan.title}: ${m.tracks.size} songs (short of ${MixEngine.Target})"
            if (m.tracks.map { it.id }.toSet().size != m.tracks.size || dupKeys > 0) problems += "$name ${m.plan.title}: repeated songs"
            if (perArtist > MixEngine.PerArtist) problems += "$name ${m.plan.title}: $perArtist songs by one artist"
            val theme = m.plan.theme
            if (theme is MixTheme.Language) {
                // the same rule the engine uses: the song's own label, its title, or (for the person's own favourites)
                // the one language their artist sings in
                val wrong = m.tracks.filter { (langs.of(it) ?: Lexicon.guess(it.title) ?: taste.languageOf(it)) != theme.language }
                if (wrong.isNotEmpty()) problems += "$name ${m.plan.title}: ${wrong.size} not known to be ${theme.language}: ${wrong.take(3).map { it.title }}"
            }
            if (expectLangs != null && (theme is MixTheme.MoodOf || theme == MixTheme.Super || theme == MixTheme.Discovery)) {
                val outside = m.tracks.filter { langs.of(it)?.let { l -> l !in expectLangs } ?: false }
                if (outside.size > m.tracks.size / 10) problems += "$name ${m.plan.title}: ${outside.size} songs outside $expectLangs: ${outside.take(3).map { it.title + " (" + langs.of(it) + ")" }}"
            }
        }
        return problems
    }

    /** whether yt-dlp can resolve a stream for each id (the same lookup REPLAY plays through) */
    private suspend fun playableIds(ids: List<String>): Set<String> = coroutineScope {
        val yt = Tools.ytDlp ?: return@coroutineScope emptySet()
        val gate = Semaphore(6)
        ids.chunked(10).map { chunk ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    Tools.run(yt, "-f", "bestaudio[ext=m4a]/bestaudio", "--ignore-errors", "--no-warnings", "--simulate", "--print", "id",
                        *chunk.map { "https://music.youtube.com/watch?v=$it" }.toTypedArray(), timeoutSec = 240)
                        ?.lines()?.map { it.trim() }?.filter { it in chunk }.orEmpty()
                }
            }
        }.awaitAll().flatten().toSet()
    }

    @Test
    fun recommendationsForFiveListenersAndThisPc() = runBlocking {
        if (!live) return@runBlocking
        val problems = ArrayList<String>()
        log("# REPLAY 2.0 recommendation test (live catalogue), ${java.time.LocalDateTime.now().withNano(0)}")
        val profiles = listOf(
            Triple("Punjabi listener", listOf("top punjabi songs"), setOf("punjabi")),
            Triple("Hindi listener", listOf("top hindi songs bollywood"), setOf("hindi")),
            Triple("English listener", listOf("top english pop songs"), setOf("english")),
            Triple("Mixed listener (Punjabi + English)", listOf("top punjabi songs", "top english pop songs"), setOf("punjabi", "english")),
        )
        for ((name, queries, langsExpected) in profiles) {
            log("\n## $name")
            val p = syntheticProfile(queries, if (queries.size == 2) listOf(3, 2) else listOf(3))
            problems += check(name, libraryFor(name) { p }, langsExpected)
        }
        log("\n## New listener (no history, chose Punjabi)")
        problems += check("New listener", libraryFor("new") { Profile(emptyList(), emptyList(), hints = listOf("punjabi")) }, setOf("punjabi"))

        log("\n## This PC's real synced library")
        val mine = MixBook.mixes(refresh = true)
        val realLangs = MixBook.library.taste().topLanguages(0.05).toSet()
        problems += check("This PC", MixBook.library, realLangs)
        // every song of every real mix is checked for a playable stream
        val ids = mine.flatMap { it.tracks.map(Track::id) }.distinct()
        val t0 = System.currentTimeMillis()
        val ok = playableIds(ids)
        log("\nPlayable check (yt-dlp stream lookup) of all ${ids.size} songs in this PC's mixes: ${ok.size} playable, ${ids.size - ok.size} not (${(System.currentTimeMillis() - t0) / 1000} s)")
        mine.forEach { m -> val bad = m.tracks.filter { it.id !in ok }; if (bad.isNotEmpty()) log("  ${m.plan.title}: not playable: ${bad.map { it.title }}") }
        if (ids.size - ok.size > ids.size / 50) problems += "more than 2% of real mix songs failed the stream check"

        log("\n## Problems\n" + (problems.joinToString("\n") { "- $it" }.ifBlank { "none" }))
        out.parentFile.mkdirs(); out.writeText(report.toString())
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun homeFeedFromThisPc() = runBlocking {
        if (!live) return@runBlocking
        val lib = MixBook.library
        val taste = lib.taste()
        val langs = taste.topLanguages(0.05).toSet()
        val out = StringBuilder("# Home rows from this PC's real library, ${java.time.LocalDateTime.now().withNano(0)}\n")
        fun line(s: String) { println("LIVE> $s"); out.appendLine(s) }
        val problems = ArrayList<String>()
        val s0 = lib.suggestions(0)
        val s1 = lib.suggestions(1)
        line("Suggested for You: ${s0.size} songs (all individual songs), languages ${s0.groupingBy { MixBook.languages.of(it) ?: "unknown" }.eachCount()}, e.g. ${s0.take(5).joinToString { it.title + " – " + it.artists.firstOrNull() }}")
        line("  already in the listener's history: ${s0.count { it.id in taste.known }}; New picks round: ${s1.size} songs, ${s1.count { t -> s0.any { it.id == t.id } }} repeated")
        if (s0.size < 20) problems += "Suggested for You has only ${s0.size} songs"
        if (s0.any { it.id in taste.known }) problems += "Suggested for You repeats songs already played"
        if (s1.any { t -> s0.any { it.id == t.id } }) problems += "New picks repeated earlier suggestions"
        if (s0.any { t -> MixBook.languages.of(t)?.let { it !in langs } == true }) problems += "Suggested for You has songs outside the listener's languages"
        val topArtist = taste.artistScore.entries.filter { it.value > 0 && !com.etclabs.replay.intel.Languages.isLabel(it.key) }.maxByOrNull { it.value }?.key
        val name = taste.known.values.firstOrNull { it.artistKey == topArtist }?.artists?.firstOrNull()
        if (name != null) line("Artists close to $name (ListenBrainz + Deezer): ${lib.graph.similar(name).take(10).joinToString { it.first + " " + "%.2f".format(it.second) }}")
        val again = lib.listenAgain()
        line("Listen Again: ${again.size} songs, all from the history: ${again.all { it.id in taste.known }}, e.g. ${again.take(5).joinToString { it.title }}")
        if (!again.all { it.id in taste.known }) problems += "Listen Again has songs never played"
        val maybe = lib.maybeYouLike()
        line("Maybe You Like This: ${maybe.size} songs, by artists already played ${maybe.count { taste.affinity(it) > 0 }}, overlap with Suggested ${maybe.count { t -> s0.any { it.id == t.id } }}")
        val rel = lib.newReleases()
        line("New Releases: ${rel.size}, languages ${rel.groupingBy { it.language ?: "?" }.eachCount()}, dates ${rel.mapNotNull { it.released }.minOrNull()} to ${rel.mapNotNull { it.released }.maxOrNull()}, e.g. ${rel.take(5).joinToString { it.title + " (" + it.released + ")" }}")
        if (rel.any { it.released == null || it.released!!.isBefore(java.time.LocalDate.now().minusDays(80)) }) problems += "New Releases has old or undated items"
        for (l in lib.languages().take(3)) {
            val tr = lib.trending(l)
            line("Trending in $l: ${tr.size}, e.g. ${tr.take(4).joinToString { it.title + " – " + it.artist }}")
        }
        val sample = rel.take(5)
        val playable = sample.mapNotNull { lib.playable(it) }
        line("New Releases found in the playable catalogue: ${playable.size} of ${sample.size} (${playable.joinToString { it.title + " → " + it.id }})")
        line("Top searches now: ${lib.topSearches().take(8)}")
        line("Problems: " + problems.ifEmpty { listOf("none") }.joinToString("; "))
        java.io.File("G:/ETC-Music/build-output/testing-2.0/home-feed-report.md").writeText(out.toString())
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun newListenerHomeIsNeverEmpty() = runBlocking {
        if (!live) return@runBlocking
        val out = StringBuilder("# Home for a brand-new listener (no history, no likes, no account), ${java.time.LocalDateTime.now().withNano(0)}\n")
        fun line(s: String) { println("LIVE> $s"); out.appendLine(s) }
        val problems = ArrayList<String>()
        for ((name, hints) in listOf("no languages chosen" to emptyList<String>(), "picked Punjabi" to listOf("punjabi"), "picked English" to listOf("english"))) {
            val lib = libraryFor("fresh-$name") { Profile(emptyList(), emptyList(), hints = hints) }
            line("\n## New listener, $name")
            val sug = lib.suggestions(0); val maybe = lib.maybeYouLike(); val artists = lib.popularArtists(); val rel = lib.newReleases(); val disc = lib.discover(); val chill = lib.mood(com.etclabs.replay.intel.Mood.Chill)
            line("Suggested for You: ${sug.size} songs, languages ${sug.groupingBy { MixBook.languages.of(it) ?: "unknown" }.eachCount()}, e.g. ${sug.take(4).joinToString { it.title + " – " + it.artists.firstOrNull() }}")
            line("Maybe You Like This: ${maybe.size}; Popular Artists: ${artists.size} (${artists.count { it.second != null }} with real pictures), e.g. ${artists.take(5).joinToString { it.first }}")
            line("New Releases: ${rel.size}; Discover: ${disc.size}; Chill mood: ${chill.size}")
            if (sug.size < 12) problems += "$name: Suggested for You has ${sug.size}"
            if (maybe.size < 12) problems += "$name: Maybe You Like This has ${maybe.size}"
            if (artists.size < 5) problems += "$name: Popular Artists has ${artists.size}"
            if (rel.isEmpty()) problems += "$name: no New Releases"
            if (disc.size < 12) problems += "$name: Discover has ${disc.size}"
            if (hints.isNotEmpty() && sug.count { MixBook.languages.of(it)?.let { l -> l !in hints } == true } > sug.size / 4) problems += "$name: Suggested ignores the picked language"
        }
        line("Problems: " + problems.ifEmpty { listOf("none") }.joinToString("; "))
        java.io.File("G:/ETC-Music/build-output/testing-2.0/new-listener-report.md").writeText(out.toString())
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun queueModesAndPriority() = runBlocking {
        if (!live) return@runBlocking
        val volume = Settings.getFloat("volume", 0.8f)
        // the settings file is put back exactly as it was afterwards; history is paused so test plays aren't recorded
        val settingsFile = File(System.getenv("APPDATA"), "REPLAY/settings.json")
        val settingsBefore = runCatching { settingsFile.readText() }.getOrNull()
        try {
            Player.setVolume(0f)
            Settings.put("pauseHistory", true)
            // one song picked on its own: it plays first, then its own radio (never a list it was picked from)
            val seed = Search.songs("Brown Munde AP Dhillon").first()
            Player.playSongRadio(seed)
            waitFor(90_000) { Player.queue.value.size > 10 }
            val q = Player.queue.value
            println("LIVE> song radio: ${q.size} songs, first ${q.take(6).map { it.title }}")
            assertEquals(seed.id, q.first().id, "the picked song plays first")
            assertEquals(q.size, q.map { it.id }.toSet().size, "no song twice in the radio")
            assertTrue(q.drop(1).all { it.id in Player.auto.value }, "the radio's songs are marked as recommendations")
            // a song added by hand goes ahead of every recommendation; Play Next goes right after the current song
            val added = Search.songs("Kesariya Arijit Singh").first()
            val next = Search.songs("Tum Hi Ho Arijit").first()
            Player.addToQueue(added)
            Player.playNext(next)
            val q2 = Player.queue.value
            val i = Player.index.value
            println("LIVE> after Play Next + Add to queue: ${q2.drop(i).take(4).map { it.title }}")
            assertEquals(next.id, q2[i + 1].id, "Play Next is right after the current song")
            assertEquals(added.id, q2[i + 2].id, "a song added by hand comes before the radio's songs")
            // a section or a mix plays in its own order, with nothing mixed in
            val section = Search.songs("Diljit Dosanjh").take(6)
            Player.play(section, 0, "Test section")
            assertEquals(section.map { it.id }, Player.queue.value.map { it.id }, "a section plays in its order")
            assertTrue(Player.auto.value.isEmpty() && Player.manual.value.isEmpty())
        } finally {
            Player.shutdown()
            Player.setVolume(volume)
            settingsBefore?.let { settingsFile.writeText(it) }
        }
    }

    private suspend fun waitFor(ms: Long, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok() && System.currentTimeMillis() < end) delay(250)
    }
}

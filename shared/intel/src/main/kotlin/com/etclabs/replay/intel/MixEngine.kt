// MixEngine.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.random.Random

/** where songs come from; each app answers from its own catalogue connection (the same YouTube Music catalogue) */
interface Catalogue {
    /** the catalogue's radio for [seed]: songs that go with it */
    suspend fun radio(seed: Track): List<Track>
    /** songs from the catalogue's playlists found for [query] ("sad punjabi songs"), at most [playlists] playlists */
    suspend fun playlistSongs(query: String, playlists: Int = 2): List<Track>
    /** the catalogue's best match for a song named by [query] ("Lover Diljit Dosanjh"), or null */
    suspend fun findSong(query: String): Track? = null
}

/**
 * A mood a mix or a mood collection can be about: the words the catalogue's playlists use for it, and the words in a
 * song's own title that show the person's own songs in that mood ("dard", "bewafa" and "tanha" are sad).
 */
enum class Mood(val label: String, val words: String, val hints: List<String>, val alt: String = words) {
    Sad("Sad", "sad", listOf("sad", "dard", "bewafa", "tanha", "judaai", "alone", "broken", "tears", "breakup", "heartbreak", "yaad", "rona", "dukh", "lonely"), "heartbreak"),
    Chill("Chill", "chill", listOf("chill", "lofi", "lo-fi", "acoustic", "unplugged", "slowed", "calm", "soft"), "soft relaxing"),
    Happy("Happy", "happy", listOf("happy", "smile", "sunshine", "good", "khush"), "feel good"),
    Romantic("Romantic", "romantic love", listOf("love", "ishq", "pyaar", "pyar", "mohabbat", "sanam", "jaan", "dil", "romantic"), "love"),
    Energy("Energy", "energetic", listOf("power", "beast", "energy", "attitude", "boss", "hype"), "high energy"),
    Workout("Workout", "workout", listOf("workout", "gym", "power", "beast", "pump"), "gym motivation"),
    Focus("Focus", "focus study", listOf("focus", "study", "instrumental", "piano", "lofi"), "calm instrumental"),
    LateNight("Late Night", "late night", listOf("night", "raat", "midnight", "moon", "chann", "late"), "night drive"),
    Relaxing("Relaxing", "relaxing", listOf("relax", "calm", "peaceful", "soothing", "acoustic"), "peaceful"),
    Party("Party", "party", listOf("party", "dance", "club", "nachna", "bhangra", "nach", "dj"), "dance"),
    Rainy("Rainy", "rain", listOf("rain", "baarish", "barish", "barsaat", "monsoon", "saawan", "sawan"), "monsoon"),
    ;

    fun matches(track: Track): Boolean {
        val t = track.title.lowercase()
        return hints.any { Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(t) }
    }
}

/** what a mix is about */
sealed interface MixTheme {
    data object Super : MixTheme
    data class Language(val language: String) : MixTheme
    data class GenreOf(val genre: Genre) : MixTheme
    data class MoodOf(val mood: Mood) : MixTheme
    data object Discovery : MixTheme
}

/** one of a person's mixes: its stable id (the same on every device), its name and line, and its theme */
data class MixPlan(val id: String, val title: String, val description: String, val theme: MixTheme, val starter: Boolean)

data class Mix(val plan: MixPlan, val tracks: List<Track>, val day: LocalDate) {
    /** whether the mix reached its full [MixEngine.Target]; a short one is shown with its real count, never padded */
    val complete: Boolean get() = tracks.size >= MixEngine.Target
}

/** a forgotten favourite and the line it's shown with */
data class Gem(val track: Track, val line: String)

/**
 * REPLAY's mixes, the same on Android and Windows: Super Mix plus eight mixes with their own identities (the person's
 * languages, the genres they play, moods, and Discovery), made fresh each day from the synced history ([Taste]).
 *
 * Same person, same day, same mixes on both devices: every choice that isn't decided by taste is decided by a random
 * generator seeded with the account, the local date and the mix (only the catalogue's answers can differ a little).
 *
 * Rules every mix keeps:
 * - [Target] songs, gathered in rounds (more radios, then the catalogue's playlists for the theme) until there are
 *   enough that fit; a mix that still has fewer says so ([Mix.complete]) and is never padded with unrelated songs;
 * - each song once (the same song uploaded twice counts once), at most [PerArtist] by one artist, no disliked songs,
 *   no artist the person keeps skipping, nothing that isn't a single playable song (no jukeboxes, no 2-hour videos);
 * - a language mix holds only songs known to be in its language; mood, Super and Discovery mixes keep to the person's
 *   own languages in the person's own proportions;
 * - at most a third of yesterday's songs come back, so a mix changes every day without becoming a stranger.
 */
class MixEngine(private val catalogue: Catalogue, private val languages: Languages, private val graph: ArtistGraph? = null) {

    /**
     * Songs by artists close to the ones this person plays most (ListenBrainz's listening sessions and Deezer's related
     * artists, combined in [ArtistGraph]), with each artist's closeness: the artists' best-known songs and those songs'
     * radios. Empty when no source answers; REPLAY then recommends from listening alone.
     */
    private suspend fun fromSimilarArtists(taste: Taste, artists: Int = 8): Pair<List<Track>, Map<String, Double>> {
        val g = graph ?: return emptyList<Track>() to emptyMap()
        val top = taste.artistScore.entries.filter { it.value > 0 && !Languages.isLabel(it.key) }.sortedByDescending { it.value }.take(6)
        val names = top.mapNotNull { (k, _) -> taste.known.values.firstOrNull { it.artistKey == k }?.artists?.firstOrNull() }
        // at most 15 s: what the sources haven't answered by then is kept for next time (each answer is cached)
        val close = kotlinx.coroutines.withTimeoutOrNull(15_000) { runCatching { g.around(names, taste.artistScore, exclude = taste.artistScore.filterValues { it > 0 }.keys) }.getOrDefault(emptyList()) }.orEmpty().take(artists)
        if (close.isEmpty()) return emptyList<Track>() to emptyMap()
        val closeness = close.associate { Languages.keyOf(it.first) to it.second }
        val songs = coroutineScope {
            close.map { (name, _) ->
                async {
                    val top1 = runCatching { catalogue.findSong(name) }.getOrNull()?.takeIf { t -> t.artistKeys.any { it.contains(Languages.keyOf(name)) || Languages.keyOf(name).contains(it) } }
                    if (top1 == null) emptyList() else listOf(top1) + runCatching { catalogue.radio(top1) }.getOrDefault(emptyList()).take(12)
                }
            }.awaitAll()
        }.flatten()
        return distinctSongs(songs) to closeness
    }

    /** the person's nine mixes: Super Mix first, then eight with their own identities, from what they listen to */
    fun plan(taste: Taste): List<MixPlan> {
        val out = ArrayList<MixPlan>()
        val starter = taste.isNew
        out += MixPlan("super", "Super Mix", if (starter) "A start from what you've played so far" else "All of your music, together", MixTheme.Super, starter)
        val langs = taste.topLanguages(0.10).take(3)
        langs.forEach { lang ->
            out += MixPlan("lang:$lang", "${Languages.display(lang)} Mix", "${Languages.display(lang)} songs picked for you", MixTheme.Language(lang), starter)
        }
        taste.topGenres().take(2).forEach { g ->
            out += MixPlan("genre:${g.name.lowercase()}", "${g.label} Mix", "${g.label} you'll like, from the artists you play", MixTheme.GenreOf(g), starter)
        }
        val moods = listOf(Mood.Sad, Mood.Chill, Mood.Energy, Mood.Romantic, Mood.Happy, Mood.LateNight, Mood.Party)
        for (m in moods) {
            if (out.size >= 8) break
            out += MixPlan("mood:${m.name.lowercase()}", "${m.label} Mix", moodLine(m, taste.topLanguages(0.10).take(2)), MixTheme.MoodOf(m), starter)
        }
        out += MixPlan("discovery", "Discovery Mix", "New songs and artists close to your taste", MixTheme.Discovery, starter)
        return out
    }

    /** today's [plan] mix: [previous] is the same mix's songs from the last day it was made (to limit repeats) */
    suspend fun make(plan: MixPlan, taste: Taste, account: String, day: LocalDate, previous: List<String> = emptyList()): Mix {
        val rnd = seeded(account, day, plan.id)
        // half again as many as needed, so songs held back for being in yesterday's mix still leave a full mix
        val size = if (previous.isEmpty()) Target else Target + Target / 2
        val tracks = when (val th = plan.theme) {
            MixTheme.Super -> superMix(taste, rnd, size)
            is MixTheme.Language -> languageMix(th.language, taste, rnd, size)
            is MixTheme.GenreOf -> genreMix(th.genre, taste, rnd, size)
            is MixTheme.MoodOf -> moodTracks(th.mood, taste, rnd, size)
            MixTheme.Discovery -> discovery(taste, rnd, size)
        }
        val kept = limitRepeats(tracks, previous, rnd).take(Target)
        return Mix(plan, if (kept.size < Target) topUp(plan.theme, kept, taste, rnd) else kept, day)
    }

    /**
     * A mix that came out short of [Target] is filled from more of its own sources: the catalogue's radios for songs
     * already in it and the theme's own playlists. A song is only added if it truly belongs: in the mix's language, from
     * the genre's or mood's own playlists or by an artist already in the mix, in the person's languages for Super Mix and
     * Discovery. Never padded with unrelated songs: if the catalogue has no more that fit, the mix stays shorter.
     */
    private suspend fun topUp(theme: MixTheme, current: List<Track>, taste: Taste, rnd: Random): List<Track> {
        val langs = taste.topLanguages(0.10).take(3)
        val trusted = HashSet<String>()
        val candidates = runCatching {
            kotlinx.coroutines.withTimeout(40_000) {
                coroutineScope {
                    val radios = current.shuffled(rnd).take(5).map { seed -> async { runCatching { catalogue.radio(seed) }.getOrDefault(emptyList()) } }
                    val queries = when (theme) {
                        is MixTheme.Language -> listOf("${theme.language} hit songs", "best ${theme.language} songs")
                        is MixTheme.GenreOf -> listOf("${theme.genre.query} songs") + langs.take(1).map { "${it} ${theme.genre.query} songs" }
                        is MixTheme.MoodOf -> listOf("${theme.mood.alt} songs") + langs.take(2).map { "${theme.mood.words} $it songs" }
                        else -> langs.take(2).map { "$it hit songs" }
                    }
                    val lists = queries.map { q -> async { runCatching { catalogue.playlistSongs(q, 2) }.getOrDefault(emptyList()).onEach { trusted += it.id } } }
                    (lists.awaitAll().flatten() + radios.awaitAll().flatten())
                }
            }
        }.getOrDefault(emptyList())
        val artists = current.map { it.artistKey }.toSet()
        fun fits(t: Track): Boolean = when (theme) {
            is MixTheme.Language -> languages.of(t) == theme.language || (languages.of(t) == null && Lexicon.guess(t.title) == theme.language)
            is MixTheme.GenreOf -> t.id in trusted || t.artistKey in artists
            is MixTheme.MoodOf -> (t.id in trusted || t.artistKey in artists) && (langs.isEmpty() || languages.of(t)?.let { it in langs } != false)
            else -> langs.isEmpty() || languages.of(t)?.let { it in langs } == true
        }
        val out = ArrayList(current)
        val seen = HashSet<String>().apply { current.forEach { add(it.id); add(songKey(it)) } }
        val perArtist = HashMap<String, Int>().apply { current.forEach { merge(it.artistKey, 1, Int::plus) } }
        for (t in candidates.shuffled(rnd)) {
            if (out.size >= Target) break
            if (!taste.allows(t) || !playable(t) || !fits(t) || t.id in seen || songKey(t) in seen) continue
            if ((perArtist[t.artistKey] ?: 0) >= PerArtist + 1) continue
            seen += t.id; seen += songKey(t); perArtist.merge(t.artistKey, 1, Int::plus)
            out += t
        }
        return out
    }

    /** a mood collection for any [mood] (the moods page): the mood, in the person's languages, by artists near their taste */
    suspend fun mood(mood: Mood, taste: Taste, account: String, day: LocalDate): List<Track> {
        val rnd = seeded(account, day, "mood:" + mood.name)
        val made = moodTracks(mood, taste, rnd)
        return if (made.size < Target) topUp(MixTheme.MoodOf(mood), made, taste, rnd) else made
    }

    /**
     * Songs this person loved and hasn't played in a while (never disliked or skipped ones): played three times or
     * more, or liked, and quiet for three weeks (six for heavy listeners); liked songs barely ever played count too.
     */
    fun forgottenGems(taste: Taste, account: String, day: LocalDate, limit: Int = Target): List<Gem> {
        val rnd = seeded(account, day, "gems")
        val quietFor = if (taste.listens > 300) 45L else 21L
        val cutoff = taste.now - quietFor * Taste.DayMs
        val candidates = taste.known.values.filter { t ->
            taste.allows(t) && playable(t) && (taste.lastPlayed[t.id] ?: 0L) < cutoff && ((taste.plays[t.id] ?: 0) >= 3 || t.id in taste.liked)
        }.sortedByDescending { (taste.plays[it.id] ?: 0) + (if (it.id in taste.liked) 3 else 0) }
        // the strongest always qualify; which of them show today turns with the day
        val picked = capArtists(distinctSongs(candidates.take(limit * 2).shuffled(rnd)), PerArtist).take(limit)
        return picked.map { t ->
            val ageDays = (taste.now - (taste.lastPlayed[t.id] ?: taste.now)) / Taste.DayMs
            Gem(t, gemLine(t, taste, ageDays, rnd))
        }
    }

    /** Discover: songs and artists this person hasn't heard, connected to what they love, in their languages */
    suspend fun discover(taste: Taste, account: String, day: LocalDate): List<Track> = discovery(taste, seeded(account, day, "discover"))

    // ---- the mixes -----------------------------------------------------------------------------------------

    private suspend fun languageMix(lang: String, taste: Taste, rnd: Random, size: Int = Target): List<Track> {
        val favourites = taste.favourites(lang, 80)
        val seeds = favourites.take(24).shuffled(rnd)
        val fromPlaylist = HashSet<String>()
        val fresh = gather(
            need = size * 2,
            sources = listOf(
                { radios(seeds.take(6)) },
                { radios(seeds.drop(6).take(6)) },
                { catalogue.playlistSongs("top $lang songs", 2).onEach { fromPlaylist += it.id } },
                { catalogue.playlistSongs("latest $lang hits", 2).onEach { fromPlaylist += it.id } },
            ),
        ) { t ->
            taste.allows(t) && t.id !in taste.known &&
                // only songs known to be in this language; a playlist song JioSaavn doesn't know needs its title to say so
                (languages.of(t) == lang || (languages.of(t) == null && t.id in fromPlaylist && Lexicon.guess(t.title) == lang))
        }
        val familiar = capArtists(favourites.shuffled(rnd), PerArtist).take(size * 3 / 10)
        return assemble(familiar, rank(fresh, taste, rnd), taste, size)
    }

    private suspend fun genreMix(genre: Genre, taste: Taste, rnd: Random, size: Int = Target): List<Track> {
        val mine = taste.favourites(limit = 400).filter { taste.inGenre(it, genre) }
        val langs = taste.topLanguages(0.10)
        // a genre's own playlists say what belongs in it; their artists count as the genre's artists for the radios
        val fromPlaylist = HashSet<String>()
        val playlistArtists = HashSet<String>()
        // how often each artist turns up across the genre's sources: one stray song in a playlist isn't the genre
        val hits = HashMap<String, Int>()
        fun count(list: List<Track>) = list.also { l -> l.forEach { hits[it.artistKey] = (hits[it.artistKey] ?: 0) + 1 } }
        val local = genre == Genre.Devotional || genre == Genre.Sufi || genre == Genre.Bhangra
        val fresh = gather(
            need = size * 2,
            sources = listOf(
                { count(catalogue.playlistSongs(genre.query, 3)).onEach { fromPlaylist += it.id; playlistArtists += it.artistKey } },
                { count(radios(mine.take(20).shuffled(rnd).take(6))) },
                { (if (local && langs.isNotEmpty()) catalogue.playlistSongs("${genre.query} ${langs.first()}", 2) else catalogue.playlistSongs("best ${genre.query}", 2)).also { count(it) }.onEach { fromPlaylist += it.id; playlistArtists += it.artistKey } },
                { langs.take(2).flatMap { l -> catalogue.playlistSongs("$l ${genre.label.lowercase()} songs", 2) }.also { count(it) }.onEach { fromPlaylist += it.id; playlistArtists += it.artistKey } },
            ),
        ) { t ->
            taste.allows(t) && t.id !in taste.known &&
                (genre.matches(t) || taste.inGenre(t, genre) ||
                    // found with the genre, and not by an artist this person plays for something else entirely
                    ((t.id in fromPlaylist || t.artistKey in playlistArtists) && (hits[t.artistKey] ?: 0) >= 2 && (taste.artistScore[t.artistKey] ?: 0.0) <= 0.0)) &&
                // a devotional or bhangra mix keeps to the person's languages; funk, lo-fi or hip-hop can come from anywhere
                (!local || langs.isEmpty() || languages.of(t)?.let { it in langs } ?: true)
        }
        return assemble(mine.shuffled(rnd).take(size * 3 / 10), rank(fresh, taste, rnd), taste, size)
    }

    private suspend fun moodTracks(mood: Mood, taste: Taste, rnd: Random, size: Int = Target): List<Track> {
        val langs = taste.topLanguages(0.10).take(3)
        // the person's own songs in this mood (their titles say so), a fifth of the mix at most
        val familiar = taste.favourites(limit = 400).filter { mood.matches(it) && (langs.isEmpty() || taste.languageOf(it) in langs) }.shuffled(rnd).take(size / 5)
        if (langs.isEmpty()) {
            val pool = gather(size * 2, listOf({ catalogue.playlistSongs("${mood.words} songs", 3) }, { catalogue.playlistSongs("best ${mood.words} songs", 2) }, { catalogue.playlistSongs("${mood.words} playlist", 3) }), grow = false) { taste.allows(it) }
            return assemble(familiar, rank(pool, taste, rnd, tasteWeight = 2.0), taste, size)
        }
        // each language gets its share of the mix, from the mood's own playlists in that language
        val total = langs.sumOf { taste.languageShare[it] ?: 0.0 }.takeIf { it > 0 } ?: 1.0
        val byLang = coroutineScope {
            langs.map { lang ->
                async {
                    val quota = ((size - familiar.size) * (taste.languageShare[lang] ?: 0.0) / total).roundToInt().coerceAtLeast(6)
                    val fromQuery = HashSet<String>()
                    val pool = gather(
                        need = quota * 2,
                        sources = listOf(
                            { catalogue.playlistSongs("${mood.words} $lang songs", 3).onEach { fromQuery += it.id } },
                            { catalogue.playlistSongs("$lang ${mood.words} hits", 2).onEach { fromQuery += it.id } },
                            { catalogue.playlistSongs("best ${mood.words} $lang songs", 2).onEach { fromQuery += it.id } },
                            { catalogue.playlistSongs("$lang ${mood.words} playlist", 3).onEach { fromQuery += it.id } },
                            { catalogue.playlistSongs("$lang ${mood.alt} songs", 3).onEach { fromQuery += it.id } },
                        ),
                        grow = false,
                    ) { t ->
                        if (!taste.allows(t)) return@gather false
                        val l = languages.of(t)
                        // a song found for "sad punjabi songs" counts as Punjabi unless it's known to be in another
                        // language or its title clearly is
                        l == lang || (l == null && t.id in fromQuery && Lexicon.guess(t.title).let { it == null || it == lang })
                    }
                    Triple(lang, quota, rank(pool, taste, rnd, tasteWeight = 2.0) { if (languages.of(it) == null) -1.0 else 0.0 })
                }
            }.awaitAll()
        }
        // shares first; a language that came up short leaves its places to the person's other languages, never others
        val firstPass = byLang.flatMap { (_, quota, list) -> list.take(quota) }
        val rest = byLang.flatMap { (_, quota, list) -> list.drop(quota) }
        return assemble(familiar, interleave(firstPass, byLang.map { it.first }) + rest, taste, size)
    }

    private suspend fun discovery(taste: Taste, rnd: Random, size: Int = Target): List<Track> {
        val langs = taste.topLanguages(0.05).toSet()
        val seeds = taste.favourites(limit = 40).shuffled(rnd).take(8)
        if (seeds.isEmpty()) {
            // a new listener has nothing to grow radios from yet: the catalogue's popular playlists in their languages
            val pool = gather(size * 2, listOf({ startingPool(langs.toList()) })) { taste.allows(it) && (langs.isEmpty() || languages.of(it) in langs) }
            return assemble(emptyList(), rank(pool, taste, rnd), taste, size)
        }
        // how strongly a new artist is connected to this person: in how many of their favourites' radios it turns up
        val links = HashMap<String, Int>()
        val raw = coroutineScope { seeds.map { s -> async { runCatching { catalogue.radio(s) }.getOrDefault(emptyList()) } }.awaitAll() }
        val (similar, closeness) = fromSimilarArtists(taste)
        languages.learn((raw.flatten() + similar).distinctBy { it.id }, 20_000, 140, 6)
        val pools = raw.map { p -> p.map(languages::withRealArtist) }
        pools.forEach { p -> p.map { it.artistKey }.toSet().forEach { a -> links[a] = (links[a] ?: 0) + 1 } }
        // an artist the similarity sources name counts as a connection too (two when they agree strongly)
        closeness.forEach { (a, c) -> links[a] = (links[a] ?: 0) + (1 + c).toInt() }
        val pool = (pools.flatten() + similar.map(languages::withRealArtist)).distinctBy { it.id }
        fun fits(t: Track) = taste.allows(t) && playable(t) && t.id !in taste.known && (langs.isEmpty() || languages.of(t) in langs)
        var fresh = pool.filter(::fits)
        if (fresh.size < size * 2) {
            // a second step out: the radios of the best-connected new songs
            val more = radios(fresh.sortedByDescending { links[it.artistKey] ?: 0 }.take(4)).also { languages.learn(it, 15_000, 80, 6) }.map(languages::withRealArtist)
            fresh = (fresh + more.filter(::fits)).distinctBy { it.id }
        }
        val newArtists = fresh.filter { (taste.artistScore[it.artistKey] ?: 0.0) <= 0.0 }
        val rest = fresh - newArtists.toSet()
        // new artists first, the best connected first; then new songs by artists already known
        val connected = newArtists.map { it to ((links[it.artistKey] ?: 0) * 1.5 + rnd.nextDouble() * 1.5) }.sortedByDescending { it.second }.map { it.first }
        return assemble(emptyList(), connected + rank(rest, taste, rnd), taste, size)
    }

    private suspend fun superMix(taste: Taste, rnd: Random, size: Int = Target): List<Track> {
        // favourites from every language the person plays, in proportion, then fresh songs from each language's radios
        val langs = taste.topLanguages(0.05)
        if (langs.isEmpty() && taste.known.isEmpty()) {
            val pool = startingPool(emptyList()).filter { taste.allows(it) && playable(it) }
            return assemble(emptyList(), rank(pool, taste, rnd), taste, size)
        }
        val share = { l: String -> taste.languageShare[l] ?: 0.0 }
        if (taste.known.isEmpty()) {
            // languages chosen but nothing played yet: the catalogue's popular songs in those languages
            val pool = gather(size * 2, listOf({ startingPool(langs) })) { taste.allows(it) && languages.of(it) in langs }
            return assemble(emptyList(), rank(pool, taste, rnd), taste, size)
        }
        val favourites = if (langs.isEmpty()) taste.favourites(limit = 30)
        else langs.flatMap { l -> capArtists(taste.favourites(l, 200), PerArtist).take((30 * share(l)).roundToInt().coerceAtLeast(3)) }
        val seeds = (if (langs.isEmpty()) taste.favourites(limit = 16) else langs.flatMap { l -> taste.favourites(l, 12).shuffled(rnd).take((8 * share(l)).roundToInt().coerceAtLeast(1)) }).shuffled(rnd)
        val fresh = gather(size * 2, listOf({ radios(seeds.take(6)) }, { radios(seeds.drop(6).take(6)) })) { t ->
            taste.allows(t) && t.id !in taste.known && (langs.isEmpty() || languages.of(t)?.let { it in langs } ?: (taste.affinity(t) > 0))
        }
        val ranked = rank(fresh, taste, rnd)
        // keep the person's language proportions in the fresh part too
        val ordered = if (langs.size > 1) interleave(ranked, langs, weights = langs.associateWith(share)) else ranked
        // the familiar part keeps the language proportions too
        val familiar = if (langs.size > 1) interleave(favourites.shuffled(rnd), langs, weights = langs.associateWith(share)) else favourites.shuffled(rnd)
        return assemble(familiar.take(size * 35 / 100), ordered, taste, size)
    }

    // ---- Home's song rows -----------------------------------------------------------------------------------

    /**
     * Suggested for You: individual songs this person hasn't played, from the radios of songs they love, in their
     * languages; a song turning up in several of those radios ranks higher. [round] gives a fresh selection (Refresh)
     * without repeating the songs of earlier rounds that day.
     */
    suspend fun suggestions(taste: Taste, account: String, day: LocalDate, round: Int = 0, size: Int = 30, avoid: Set<String> = emptySet()): List<Track> {
        val rnd = seeded(account, day, "suggest:$round")
        val langs = taste.topLanguages(0.05).toSet()
        val seeds = taste.favourites(limit = 80).shuffled(rnd).take(7)
        if (seeds.isEmpty()) {
            val pool = gather(size * 2, listOf({ startingPool(langs.toList()) })) { taste.allows(it) && (langs.isEmpty() || languages.of(it) in langs) }
            return capArtists(rank(pool, taste, rnd), 2).filter { it.id !in avoid }.take(size)
        }
        val raw = coroutineScope { seeds.map { s -> async { runCatching { catalogue.radio(s) }.getOrDefault(emptyList()) } }.awaitAll() }
        val (similar, closeness) = fromSimilarArtists(taste, artists = 5)
        languages.learn((raw.flatten() + similar).distinctBy { it.id }, 20_000, 140, 6)
        val pools = raw.map { p -> p.map(languages::withRealArtist) } + listOf(similar.map(languages::withRealArtist))
        val links = HashMap<String, Int>()
        pools.forEach { p -> p.map { it.id }.toSet().forEach { id -> links[id] = (links[id] ?: 0) + 1 } }
        val fresh = distinctSongs(pools.flatten()).filter { t ->
            taste.allows(t) && playable(t) && t.id !in taste.known && t.id !in avoid &&
                (langs.isEmpty() || languages.of(t)?.let { it in langs } ?: (taste.affinity(t) > 0))
        }
        val ranked = fresh.map { it to (taste.affinity(it).coerceIn(-2.0, 6.0) + (links[it.id] ?: 1) * 1.2 + (closeness[it.artistKey] ?: 0.0) * 1.5 + rnd.nextDouble() * 1.5) }
            .sortedByDescending { it.second }.map { it.first }
        return capArtists(ranked, 2).take(size)
    }

    /**
     * Listen Again: the songs this person keeps coming back to (played most and lately, liked, heard through), a
     * different order each day, never ones they skip.
     */
    fun listenAgain(taste: Taste, account: String, day: LocalDate, size: Int = 30): List<Track> {
        val rnd = seeded(account, day, "again")
        val best = taste.favourites(limit = 200).filter { (taste.plays[it.id] ?: 0) >= 2 || it.id in taste.liked }
        // the strongest stay near the front; within each band of ten the order turns with the day
        return capArtists(distinctSongs(best).filter(::playable), PerArtist).take(size * 2).chunked(10).flatMap { it.shuffled(rnd) }.take(size)
    }

    /**
     * Maybe You Like This: half new songs by artists this person already plays, half songs by artists close to them,
     * from the radios of songs a little further down their favourites (so it isn't Suggested for You again).
     */
    suspend fun maybeYouLike(taste: Taste, account: String, day: LocalDate, size: Int = 30, avoid: Set<String> = emptySet()): List<Track> {
        val rnd = seeded(account, day, "maybe")
        val langs = taste.topLanguages(0.05).toSet()
        val seeds = taste.favourites(limit = 120).drop(15).shuffled(rnd).take(5).ifEmpty { taste.favourites(limit = 10) }
        if (seeds.isEmpty()) {
            val pool = gather(size * 2, listOf({ startingPool(langs.toList()) })) { t -> taste.allows(t) && t.id !in avoid && (langs.isEmpty() || languages.of(t) in langs) }
            return capArtists(rank(pool, taste, rnd), 2).take(size)
        }
        val pool = gather(size * 3, listOf({ radios(seeds) }, { fromSimilarArtists(taste, artists = 6).first })) { t ->
            taste.allows(t) && t.id !in taste.known && t.id !in avoid && (langs.isEmpty() || languages.of(t)?.let { it in langs } ?: (taste.affinity(t) > 0))
        }
        val known = rank(pool.filter { taste.affinity(it) > 0 }, taste, rnd)
        val near = rank(pool.filter { taste.affinity(it) <= 0 }, taste, rnd)
        val out = ArrayList<Track>()
        val a = known.iterator(); val b = near.iterator()
        while (out.size < size * 2 && (a.hasNext() || b.hasNext())) { if (a.hasNext()) out += a.next(); if (b.hasNext()) out += b.next() }
        return capArtists(out, 2).take(size)
    }

    /** the person's songs-to-find order of languages, for sections by language (their own first, then the app's hints) */
    fun languagesFor(taste: Taste): List<String> = taste.topLanguages(0.05).ifEmpty { listOf("hindi", "punjabi", "english") }

    // ---- helpers -------------------------------------------------------------------------------------------

    /**
     * Songs from [sources], one round at a time, until [need] of them pass [accept]: each round's songs have their
     * languages learned first, so [accept] can rely on [Languages.of]. Every song is checked once.
     */
    private suspend fun gather(need: Int, sources: List<suspend () -> List<Track>>, grow: Boolean = true, accept: (Track) -> Boolean): List<Track> {
        val seen = HashSet<String>()
        val out = ArrayList<Track>()
        suspend fun take(raw0: List<Track>) {
            val raw = raw0.filter { playable(it) && seen.add(it.id) }
            languages.learn(raw, budgetMs = 20_000, maxLookups = 120, parallel = 6)
            // songs the catalogue credits to a record label get their real singer, for the artist rules and taste
            out += raw.map(languages::withRealArtist).filter(accept)
        }
        for (source in sources) {
            if (distinctSongs(out).size >= need) break
            take(runCatching { source() }.getOrDefault(emptyList()))
        }
        // still short: a step out through the radios of songs that already fit (each song's radio is what sounds like it)
        val used = HashSet<String>()
        var rounds = 0
        while (grow && distinctSongs(out).size < need && rounds < 3) {
            val seeds = out.filter { used.add(it.id) }.take(5)
            if (seeds.isEmpty()) break
            take(radios(seeds))
            rounds++
        }
        return distinctSongs(out)
    }

    /** for someone new: the catalogue's popular playlists, in the languages they chose when there are any */
    private suspend fun startingPool(langs: List<String>): List<Track> = coroutineScope {
        val queries = if (langs.isEmpty()) listOf("top hits", "trending songs", "new music this week") else langs.take(2).flatMap { listOf("top $it songs", "latest $it hits", "new $it songs") }
        queries.map { q -> async { runCatching { catalogue.playlistSongs(q, playlists = 2) }.getOrDefault(emptyList()) } }.awaitAll()
    }.flatten().filter(::playable).distinctBy { it.id }

    private suspend fun radios(seeds: List<Track>): List<Track> = coroutineScope {
        seeds.map { s -> async { runCatching { catalogue.radio(s) }.getOrDefault(emptyList()) } }.awaitAll()
    }.flatten().distinctBy { it.id }

    /** best first: artists the person likes, [extra] per song, a little chance so equal songs aren't always in the same order */
    private fun rank(pool: List<Track>, taste: Taste, rnd: Random, tasteWeight: Double = 1.0, extra: (Track) -> Double = { 0.0 }): List<Track> =
        pool.map { it to (taste.affinity(it).coerceIn(-2.0, 6.0) * tasteWeight + extra(it) + rnd.nextDouble() * 1.5) }
            .sortedByDescending { it.second }
            .map { it.first }

    /** [tracks] taken in turns by language, each language as often as its weight (all equal when none given) */
    private fun interleave(tracks: List<Track>, langs: List<String>, weights: Map<String, Double> = emptyMap()): List<Track> {
        val queues = langs.associateWith { l -> ArrayDeque(tracks.filter { languages.of(it) == l }) }
        val others = ArrayDeque(tracks.filter { languages.of(it) !in langs })
        val credit = langs.associateWith { 0.0 }.toMutableMap()
        val out = ArrayList<Track>(tracks.size)
        while (out.size < tracks.size) {
            langs.forEach { l -> credit[l] = (credit[l] ?: 0.0) + (weights[l] ?: 1.0) }
            val pick = langs.filter { queues[it]?.isNotEmpty() == true }.maxByOrNull { credit[it] ?: 0.0 }
            if (pick == null) { out += others; break }
            out += queues.getValue(pick).removeFirst()
            credit[pick] = (credit[pick] ?: 0.0) - langs.sumOf { weights[it] ?: 1.0 }
        }
        return out
    }

    /** familiar songs spread through the fresh ones, each song once, [PerArtist] per artist, up to [size] */
    private fun assemble(familiar: List<Track>, fresh: List<Track>, taste: Taste, size: Int = Target): List<Track> {
        val out = ArrayList<Track>()
        val seen = HashSet<String>()
        val perArtist = HashMap<String, Int>()
        fun add(t: Track): Boolean {
            if (!taste.allows(t) || !playable(t) || !seen.add(t.id) || !seen.add(songKey(t))) return false
            val n = perArtist[t.artistKey] ?: 0
            if (n >= PerArtist) return false
            perArtist[t.artistKey] = n + 1
            out += t
            return true
        }
        val f = familiar.iterator()
        val n = fresh.iterator()
        // about one familiar song in every three
        while (out.size < size && (f.hasNext() || n.hasNext())) {
            var added = 0
            while (added < 2 && n.hasNext() && out.size < size) if (add(n.next())) added++
            while (f.hasNext() && out.size < size) if (add(f.next())) break
            if (!n.hasNext()) while (f.hasNext() && out.size < size) add(f.next())
        }
        return out
    }

    companion object {
        const val Target = 50
        const val PerArtist = 3

        private val videoId = Regex("[A-Za-z0-9_-]{11}")
        private val longForm = Regex("\\b(jukebox|non ?-?stop|full album|all songs|back to back|\\d+ ?(hours?|hrs)|top \\d+ songs|\\d+ songs)\\b")

        /** a single song that can be played: a real catalogue id, a title, a song's length (not a 2-hour video), not a jukebox */
        fun playable(t: Track): Boolean =
            videoId.matches(t.id) && t.title.isNotBlank() && (t.durationSec == 0 || t.durationSec in 45..900) && !longForm.containsMatchIn(t.title.lowercase())

        /** the same song uploaded twice ("Song", "Song (Official Video)") has one key */
        fun songKey(t: Track): String = "k:" + Lexicon.base(t.title, t.artists) + "|" + t.artistKey

        fun distinctSongs(tracks: List<Track>): List<Track> {
            val seen = HashSet<String>()
            return tracks.filter { seen.add(it.id) && seen.add(songKey(it)) }
        }

        /** the same numbers for the same account, day and mix, on every device */
        fun seeded(account: String, day: LocalDate, id: String): Random = Random(("$account|$day|$id").hashCode().toLong() * 1_000_003L + day.toEpochDay())

        /** at most a third of yesterday's songs come back; the rest of their places go to songs not in yesterday's mix */
        fun limitRepeats(tracks: List<Track>, previous: List<String>, rnd: Random): List<Track> {
            if (previous.isEmpty()) return tracks
            val before = previous.toHashSet()
            val kept = tracks.filter { it.id in before }.shuffled(rnd).take(Target / 3).map { it.id }.toHashSet()
            return tracks.filter { it.id !in before || it.id in kept }
        }

        fun capArtists(tracks: List<Track>, per: Int): List<Track> {
            val n = HashMap<String, Int>()
            return tracks.filter { t -> val c = n[t.artistKey] ?: 0; if (c < per) { n[t.artistKey] = c + 1; true } else false }
        }

        /** a mix's theme from its stable id ("lang:punjabi", "genre:funk", "mood:sad") */
        fun themeOf(id: String): MixTheme = when {
            id == "super" -> MixTheme.Super
            id == "discovery" -> MixTheme.Discovery
            id.startsWith("lang:") -> MixTheme.Language(id.removePrefix("lang:"))
            id.startsWith("genre:") -> MixTheme.GenreOf(Genre.entries.firstOrNull { it.name.lowercase() == id.removePrefix("genre:") } ?: Genre.LoFi)
            else -> MixTheme.MoodOf(Mood.entries.firstOrNull { it.name.lowercase() == id.removePrefix("mood:") } ?: Mood.Chill)
        }

        private fun moodLine(m: Mood, langs: List<String>): String {
            val where = when (langs.size) {
                0 -> ""
                1 -> " in ${Languages.display(langs[0])}"
                else -> " in ${Languages.display(langs[0])} and ${Languages.display(langs[1])}"
            }
            return when (m) {
                Mood.Sad -> "Emotional songs$where"
                Mood.Chill -> "Easy, mellow songs$where"
                Mood.Energy -> "Upbeat, high-energy songs$where"
                Mood.Romantic -> "Love songs$where"
                Mood.Happy -> "Feel-good songs$where"
                Mood.LateNight -> "Songs for late nights$where"
                Mood.Party -> "Party songs$where"
                else -> "${m.label} songs$where"
            }
        }

        private fun gemLine(t: Track, taste: Taste, ageDays: Long, rnd: Random): String {
            val lines = buildList {
                add("Remember this one?")
                add("You haven't played this in a while")
                if (t.id in taste.liked) add("An old favourite, rediscovered")
                if (ageDays >= 60) add("A little throwback to your music history")
            }
            return lines[rnd.nextInt(lines.size)]
        }
    }
}

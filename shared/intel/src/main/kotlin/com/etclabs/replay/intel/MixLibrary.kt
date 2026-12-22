// MixLibrary.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.intel

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** small text values a platform keeps for REPLAY's mixes (Android: SharedPreferences; Windows: a file) */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(values: Map<String, String?>)
}

/** what a platform knows about its listener, from the synced history: plays, likes, dislikes, chosen languages */
data class Profile(
    val history: List<Listen>,
    val liked: List<Track>,
    val dislikedIds: Set<String> = emptySet(),
    val dislikedArtists: Set<String> = emptySet(),
    val hints: List<String> = emptyList(),
)

/**
 * Everything REPLAY's mixes need beyond the engine, the same on Android and Windows: today's mixes made once a day
 * (by the local date) and kept, yesterday's songs remembered so tomorrow's mixes change, the listener's profile with
 * the languages of their songs learned first, and the day's mood collections, Forgotten Gems, Discover and song radios.
 * Each app supplies only its catalogue connection, its storage, its history and the account id.
 */
class MixLibrary(
    private val catalogue: Catalogue,
    val languages: Languages,
    private val store: KeyValueStore,
    private val profile: suspend () -> Profile,
    private val account: () -> String,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    /** artist similarity from ListenBrainz and Deezer, kept in this app's store for two weeks per artist */
    val graph = ArtistGraph(store)
    val engine = MixEngine(catalogue, languages, graph)

    /** where failures are reported (Android: the system log; Windows: the console); never shown as a fake reason */
    @Volatile var onError: (String, Throwable) -> Unit = { _, _ -> }
    private val radio = SongRadio(catalogue, languages)
    private val lock = Mutex()
    @Volatile private var memory: Pair<LocalDate, List<Mix>>? = null
    private val daily = ConcurrentHashMap<String, Pair<LocalDate, Any>>()
    @Volatile private var tasteCache: Pair<Long, Taste>? = null
    private val tasteLock = Mutex()

    /** today's mixes if they're already made (never builds) */
    fun ready(): List<Mix>? {
        val day = today()
        memory?.takeIf { it.first == day }?.let { return it.second }
        return stored(day)?.also { memory = day to it }
    }

    /** today's mixes: Super Mix first, then eight; [refresh] makes them again now; [parallel] mixes are made at a time */
    suspend fun mixes(refresh: Boolean = false, parallel: Int = 2, onMix: (Mix) -> Unit = {}): List<Mix> = lock.withLock {
        val day = today()
        if (!refresh) ready()?.let { return@withLock it }
        val taste = taste()
        val plans = engine.plan(taste)
        val built = plans.chunked(parallel.coerceAtLeast(1)).flatMap { group ->
            coroutineScope {
                group.map { p -> async { runCatching { engine.make(p, taste, account(), day, previous(p.id, day)) }.onFailure { onError("mix ${p.id}", it) }.getOrNull()?.also(onMix) } }.awaitAll()
            }
        }.filterNotNull()
        save(day, built)
        memory = day to built
        built
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> forToday(key: String, make: suspend () -> T): T {
        val day = today()
        daily[key]?.takeIf { it.first == day }?.let { return it.second as T }
        return make().also { if (!(it is List<*> && it.isEmpty())) daily[key] = day to it }
    }

    /** a mood collection: the mood, in this person's languages and near their taste */
    suspend fun mood(mood: Mood): List<Track> = forToday("mood:" + mood.name) { engine.mood(mood, taste(), account(), today()) }

    /** old favourites not played lately, with the line each is shown with */
    suspend fun gems(): List<Gem> = forToday("gems") { engine.forgottenGems(taste(), account(), today()) }

    /** new songs and artists close to this person's taste */
    suspend fun discover(): List<Track> = forToday("discover") { engine.discover(taste(), account(), today()) }

    // ---- Home ---------------------------------------------------------------------------------------------

    /**
     * Suggested for You, round [round] (Refresh moves to the next round; earlier rounds' songs don't come back). Someone
     * with little or no listening yet gets what's popular in their languages (their chosen ones, or the app's), found
     * in the playable catalogue; as they listen, it becomes their own.
     */
    suspend fun suggestions(round: Int = 0): List<Track> = keptTracks("suggest:$round") {
        val t = taste()
        val earlier = (0 until round).flatMap { r -> keptTracksNow("suggest:$r") }.map { it.id }.toSet()
        val personal = if (t.known.size >= 8) engine.suggestions(t, account(), today(), round, avoid = earlier) else emptyList()
        if (personal.size >= 12) return@keptTracks personal
        var out = (personal + popularSongs(t, round)).filter { it.id !in earlier && it.id !in t.known }.distinctBy { it.id }
        // if the popular lists couldn't be found in the catalogue in time, the catalogue's own popular playlists
        if (out.size < 12) out = (out + runCatching { engine.suggestions(t, account(), today(), round, avoid = earlier) }.getOrDefault(emptyList())).distinctBy { it.id }
        out.take(30)
    }

    /** Listen Again: songs this person keeps coming back to (empty until they have some: never invented) */
    suspend fun listenAgain(): List<Track> = keptTracks("again") { engine.listenAgain(taste(), account(), today()) }

    /** Maybe You Like This (never the songs already in Suggested for You); popular songs for someone new */
    suspend fun maybeYouLike(round: Int = 0): List<Track> = keptTracks(if (round == 0) "maybe" else "maybe:$round") {
        val t = taste()
        // never the songs in Suggested for You (this round or earlier) nor in earlier rounds of this row today
        val avoid = ((0..round).flatMap { r -> keptTracksNow("suggest:$r") } + (0 until round).flatMap { r -> keptTracksNow(if (r == 0) "maybe" else "maybe:$r") }).map { it.id }.toSet()
        val personal = runCatching { engine.maybeYouLike(t, account(), today(), avoid = avoid) }.onFailure { onError("maybe", it) }.getOrDefault(emptyList())
            .filter { it.id !in avoid }
        if (personal.size >= 12) personal else (personal + popularSongs(t, round + 1)).filter { it.id !in avoid && it.id !in t.known }.distinctBy { it.id }.take(30)
    }

    /** what's popular now in this person's languages, found in the playable catalogue ([round] picks a different slice) */
    private suspend fun popularSongs(t: Taste, round: Int): List<Track> {
        val langs = engine.languagesFor(t).take(3)
        val lists = langs.map { l -> runCatching { trending(l) }.getOrDefault(emptyList()) }
        val mixed = ArrayList<SaavnItem>()
        val its = lists.map { it.drop(round * 8).iterator() }
        while (mixed.size < 30 && its.any { it.hasNext() }) its.forEach { if (it.hasNext()) mixed += it.next() }
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        return coroutineScope { mixed.map { i -> async { gate.acquire(); try { runCatching { playable(i) }.getOrNull() } finally { gate.release() } } }.awaitAll() }
            .filterNotNull().filter { MixEngine.playable(it) }.distinctBy { it.id }
    }

    /**
     * Artists for someone who hasn't played enough yet to have favourites: the ones behind what's popular in their
     * languages, each with a real picture where Deezer has one.
     */
    suspend fun popularArtists(): List<Pair<String, String?>> = forToday("popartists") {
        val t = taste()
        val names = engine.languagesFor(t).take(3).flatMap { l -> runCatching { trending(l) }.getOrDefault(emptyList()) }
            .flatMap { it.artist.split(",").map(String::trim) }.filter { it.isNotBlank() && !Languages.isLabel(it) }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(14)
        names.map { it to runCatching { graph.picture(it) }.getOrNull() }
    }

    /** a real picture of [artist] (Deezer's), kept; null when there's none */
    suspend fun artistPicture(artist: String): String? = runCatching { graph.picture(artist) }.getOrNull()

    /** this person's languages, theirs first */
    suspend fun languages(): List<String> = engine.languagesFor(taste())

    /**
     * New releases in this person's languages (real release dates, the last ten weeks), newest first, with releases by
     * artists they play lifted to the front.
     */
    suspend fun newReleases(): List<SaavnItem> = forToday("releases") {
        val t = taste()
        val langs = engine.languagesFor(t).take(3)
        val byLang = langs.map { l -> l to Saavn.newReleases(l) }.filter { it.second.isNotEmpty() }
        val plays = { r: SaavnItem -> r.artist.split(",").maxOfOrNull { a -> t.artistScore[Languages.keyOf(a.trim())] ?: 0.0 } ?: 0.0 }
        val total = langs.sumOf { t.languageShare[it] ?: 0.0 }.takeIf { it > 0 } ?: 1.0
        val picked = byLang.flatMap { (l, list) ->
            val quota = (40 * ((t.languageShare[l] ?: (1.0 / langs.size)) / total)).toInt().coerceAtLeast(8)
            list.sortedWith(compareByDescending<SaavnItem> { plays(it) > 0 }.thenByDescending { it.released }).take(quota)
        }.distinctBy { it.id }
        // the listener's artists first, then everything newest first
        picked.sortedWith(compareByDescending<SaavnItem> { plays(it) > 0 }.thenByDescending { it.released }).take(40)
    }

    /** what's trending in [language], artists this person plays first */
    suspend fun trending(language: String): List<SaavnItem> = forToday("trend:$language") {
        val t = taste()
        Saavn.trending(language).sortedByDescending { r -> r.artist.split(",").maxOfOrNull { a -> t.artistScore[Languages.keyOf(a)] ?: 0.0 } ?: 0.0 }
    }

    /** what people are searching for now */
    suspend fun topSearches(): List<String> = forToday("topsearch") { Saavn.topSearches() }

    private val found = ConcurrentHashMap<String, Track>()
    private val finder = catalogue

    /** the playable catalogue song for a JioSaavn [item] (kept, so it's only looked for once) */
    suspend fun playable(item: SaavnItem): Track? = found[item.id] ?: finder.findSong(item.query)?.let { t ->
        // the catalogue's result sometimes has no artist: JioSaavn's is used, and what JioSaavn knows of its language is kept
        val named = if (t.artists.none { it.isNotBlank() && it != "null" }) t.copy(artists = item.artist.split(",").map(String::trim).filter { it.isNotBlank() }) else t
        item.language?.let { languages.teach(named, it) }
        named
    }?.also { found[item.id] = it }

    /** what follows [seed] when it's picked on its own ([SongRadio]); [first] is the catalogue's radio if already fetched */
    suspend fun songRadio(seed: Track, first: List<Track>? = null): List<Track> = radio.build(seed, cachedTaste(), first)

    /** the profile if it was made in the last ten minutes, else null (never waits) */
    fun cachedTaste(): Taste? = tasteCache?.second

    /** the person's taste from the synced history, likes and dislikes, with their songs' languages learned first */
    suspend fun taste(): Taste = tasteLock.withLock {
        tasteCache?.let { (at, t) -> if (System.currentTimeMillis() - at < 10 * 60_000L) return@withLock t }
        val p = profile()
        // the songs this person plays most, and their likes: their languages are learned once and kept
        val top = p.history.groupBy { it.track.id }.entries.sortedByDescending { it.value.size }.take(200).map { it.value.first().track }
        languages.learn(top + p.liked.take(100), budgetMs = 6_000, maxLookups = 60, parallel = 6)
        val history = p.history.map { it.copy(track = languages.withRealArtist(it.track)) }
        Taste.build(history, p.liked.map(languages::withRealArtist), p.dislikedIds, p.dislikedArtists, languageOf = { languages.of(it) }, hints = p.hints)
            .also { tasteCache = System.currentTimeMillis() to it }
    }

    /** forgets the profile, so the next mix or radio reads the history again */
    fun invalidateTaste() { tasteCache = null }

    /** forgets today's song rows (after the listener picks their languages, so the rows are made again for them) */
    fun forgetRows() {
        tasteCache = null
        val keys = daily.keys.filter { it.startsWith("suggest:") || it == "maybe" || it == "popartists" || it == "releases" || it.startsWith("trend:") || it == "discover" }
        keys.forEach { daily.remove(it) }
        store.put((0..5).associate { "row:suggest:$it" to null } + mapOf("row:maybe" to null))
    }

    // ---- keeping each day's Home rows ------------------------------------------------------------------------

    private fun trackJson(tracks: List<Track>): String = JSONArray().apply {
        tracks.forEach { t -> put(JSONObject().put("id", t.id).put("t", t.title).put("a", JSONArray(t.artists)).put("d", t.durationSec).put("w", t.artwork ?: "")) }
    }.toString()

    private fun tracksFrom(raw: String): List<Track> = runCatching {
        val a = JSONArray(raw)
        (0 until a.length()).map { j ->
            val t = a.getJSONObject(j)
            val artists = t.getJSONArray("a").let { arr -> (0 until arr.length()).map { arr.getString(it) } }
            Track(t.getString("id"), t.getString("t"), artists, t.optInt("d"), t.optString("w").ifBlank { null })
        }
    }.getOrDefault(emptyList())

    /** a row kept for the day, in memory and in the store (so the next launch shows it at once) */
    private suspend fun keptTracks(key: String, make: suspend () -> List<Track>): List<Track> {
        keptTracksNow(key).takeIf { it.isNotEmpty() }?.let { return it }
        val made = runCatching { make() }.onFailure { onError(key, it) }.getOrDefault(emptyList())
        if (made.isNotEmpty()) {
            daily[key] = today() to made
            store.put(mapOf("row:$key" to today().toString() + "\n" + trackJson(made)))
        }
        return made
    }

    private fun keptTracksNow(key: String): List<Track> {
        (daily[key]?.takeIf { it.first == today() }?.second as? List<*>)?.filterIsInstance<Track>()?.let { if (it.isNotEmpty()) return it }
        val raw = store.get("row:$key") ?: return emptyList()
        if (raw.substringBefore("\n") != today().toString()) return emptyList()
        return tracksFrom(raw.substringAfter("\n")).also { if (it.isNotEmpty()) daily[key] = today() to it }
    }

    // ---- keeping each day's mixes ---------------------------------------------------------------------------

    private fun stored(day: LocalDate): List<Mix>? {
        if (store.get("day") != day.toString()) return null
        val raw = store.get("mixes") ?: return null
        return runCatching { decode(JSONArray(raw), day) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun save(day: LocalDate, mixes: List<Mix>) {
        val values = HashMap<String, String?>()
        // the last day's songs of each mix, so the next day's can change; moved over only when the day really changed
        val oldDay = store.get("day")
        if (oldDay != null && oldDay != day.toString()) {
            runCatching { decode(JSONArray(store.get("mixes") ?: "[]"), day) }.getOrNull()?.forEach { m ->
                values["prev:" + m.plan.id] = m.tracks.joinToString(",") { it.id }
            }
        }
        values["day"] = day.toString()
        values["mixes"] = encode(mixes).toString()
        store.put(values)
    }

    /** [id]'s songs from the last day before [day] it was made */
    private fun previous(id: String, day: LocalDate): List<String> {
        val raw = if (store.get("day") == day.toString()) store.get("prev:$id")
        else runCatching { decode(JSONArray(store.get("mixes") ?: "[]"), day) }.getOrNull()?.firstOrNull { it.plan.id == id }?.tracks?.joinToString(",") { it.id }
        return raw.orEmpty().split(',').filter { it.isNotBlank() }
    }

    companion object {
        fun encode(mixes: List<Mix>): JSONArray = JSONArray().apply {
            mixes.forEach { m ->
                put(
                    JSONObject().put("id", m.plan.id).put("title", m.plan.title).put("description", m.plan.description).put("starter", m.plan.starter)
                        .put("tracks", JSONArray().apply { m.tracks.forEach { t -> put(JSONObject().put("id", t.id).put("t", t.title).put("a", JSONArray(t.artists)).put("d", t.durationSec).put("w", t.artwork ?: "")) } }),
                )
            }
        }

        fun decode(a: JSONArray, day: LocalDate): List<Mix> = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val id = o.getString("id")
            val ts = o.getJSONArray("tracks")
            Mix(
                MixPlan(id, o.getString("title"), o.getString("description"), MixEngine.themeOf(id), o.optBoolean("starter")),
                (0 until ts.length()).map { j ->
                    val t = ts.getJSONObject(j)
                    val artists = t.getJSONArray("a").let { arr -> (0 until arr.length()).map { arr.getString(it) } }
                    Track(t.getString("id"), t.getString("t"), artists, t.optInt("d"), t.optString("w").ifBlank { null })
                },
                day,
            )
        }
    }
}

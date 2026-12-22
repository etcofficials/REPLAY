// ReplayIntelligence.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.crossmix.TrackAnalysis
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.etc.EtcAutoplayContinuityKey
import com.mochyy.mochymusic.etc.EtcAutoplayDiversityKey
import com.mochyy.mochymusic.etc.EtcIntelEnabledKey
import com.mochyy.mochymusic.extensions.isAutoplay
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.utils.NotRecommended
import com.mochyy.mochymusic.utils.PreferencesCache
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * REPLAY Intelligence on the phone: it keeps track of the listening session, learns taste from the play history kept
 * here, holds the person's feedback, and puts IntelCore's rules to work for autoplay. Everything is worked out on the
 * phone; nothing here goes online by itself (REPLAY Cloud carries the feedback only if sync is on, with the settings).
 */
@Singleton
class ReplayIntelligence @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val feedback = context.getSharedPreferences(FeedbackPrefs, Context.MODE_PRIVATE)
    private val lock = Any()

    // ---- settings ---------------------------------------------------------------------------------

    private val prefs get() = PreferencesCache.current(context.dataStore)

    /** personalised recommendations; off, autoplay works as Mochy's did and no mix is personalised */
    val enabled: Boolean get() = prefs[EtcIntelEnabledKey] ?: true
    val continuity: Continuity get() = prefs[EtcAutoplayContinuityKey]?.let { runCatching { Continuity.valueOf(it) }.getOrNull() } ?: Continuity.Balanced
    val diversity: Float get() = (prefs[EtcAutoplayDiversityKey] ?: 0.5f).coerceIn(0f, 1f)

    // ---- feedback ---------------------------------------------------------------------------------

    private val _dislikedArtists = MutableStateFlow(feedback.getStringSet(KeyArtists, null).orEmpty().toSet())
    val dislikedArtists: StateFlow<Set<String>> = _dislikedArtists.asStateFlow()
    private val _boosted = MutableStateFlow(feedback.getStringSet(KeyBoosted, null).orEmpty().toSet())
    private val _moodLocked = MutableStateFlow(false)
    val moodLocked: StateFlow<Boolean> = _moodLocked.asStateFlow()

    /** "Don't recommend this artist" */
    fun dislikeArtist(name: String) = editSet(KeyArtists, _dislikedArtists) { it + name.trim().lowercase() }
    fun allowArtist(name: String) = editSet(KeyArtists, _dislikedArtists) { it - name.trim().lowercase() }

    /** "Don't recommend this song" (Mochy's own list, which the rest of the app already respects) */
    fun dislikeSong(id: String) = NotRecommended.add(id)

    /** "More like this": the song joins the session's identity and counts a little extra from now on */
    fun moreLikeThis(item: MediaItem) {
        editSet(KeyBoosted, _boosted) { (it + item.mediaId).toList().takeLast(200).toSet() }
        synchronized(lock) { anchors.addLast(signalOf(item)); trim(anchors, MaxAnchors) }
    }

    /** "Keep this mood": autoplay keeps strictly to this session until it's turned off or a new session starts */
    fun keepMood(on: Boolean) { _moodLocked.value = on }

    /** forgets what was learned: feedback, boosts and the session (the play history itself stays; it's the person's) */
    fun reset() {
        feedback.edit { clear() }
        _dislikedArtists.value = emptySet()
        _boosted.value = emptySet()
        _moodLocked.value = false
        newSession()
        tasteCache = null
    }

    private fun editSet(key: String, flow: MutableStateFlow<Set<String>>, change: (Set<String>) -> Set<String>) {
        val next = change(flow.value)
        feedback.edit { putStringSet(key, next) }
        flow.value = next
    }

    // ---- the session --------------------------------------------------------------------------------

    private val anchors = ArrayDeque<TrackSignal>()
    private val accepted = ArrayDeque<TrackSignal>()
    private val rejected = ArrayDeque<TrackSignal>()
    private val radioMembers = LinkedHashMap<String, Set<String>>()
    private var lastActivityMs = 0L
    @Volatile private var emptyStreak = 0

    /** a new queue (a song, album or playlist started by hand) or a long silence starts a new session */
    fun newSession() = synchronized(lock) {
        anchors.clear()
        accepted.clear()
        rejected.clear()
        radioMembers.clear()
        _moodLocked.value = false
    }

    /** [item] stopped playing after [playedMs] of its [durationMs]: an autoplay song listened to most of the way joins the session, one skipped early counts against its artist */
    fun onPlayed(item: MediaItem, playedMs: Long, durationMs: Long, analysis: (String) -> TrackAnalysis?) = synchronized(lock) {
        if (durationMs <= 0 || !item.isAutoplay) return@synchronized
        val fraction = playedMs.toFloat() / durationMs
        if (fraction >= 0.7f) { accepted.addLast(signalOf(item, analysis)); trim(accepted, MaxAccepted) }
        else if (fraction < 0.3f) { rejected.addLast(signalOf(item, analysis)); trim(rejected, MaxRejected) }
    }

    /** [item] began: a song the person chose is the session; a long silence before it starts a new one */
    fun onStarted(item: MediaItem?, analysis: (String) -> TrackAnalysis?) = synchronized(lock) {
        val now = System.currentTimeMillis()
        if (lastActivityMs != 0L && now - lastActivityMs > SessionGapMs) newSession()
        lastActivityMs = now
        if (item != null && !item.isAutoplay && anchors.none { it.id == item.mediaId }) {
            anchors.addLast(signalOf(item, analysis))
            trim(anchors, MaxAnchors)
        }
    }

    /** the radio [seedId] came back with, so later candidates can be checked against the session's own radios */
    fun recordRadio(seedId: String, items: List<MediaItem>) = synchronized(lock) {
        radioMembers[seedId] = items.map { it.mediaId }.toSet()
        while (radioMembers.size > 16) radioMembers.remove(radioMembers.keys.first())
    }

    /** the next radio's seed: the session's own songs in turn, never an unchosen autoplay song (see IntelCore) */
    fun seedFor(alreadySeeded: Set<String>): String? = synchronized(lock) {
        if (!enabled || anchors.isEmpty()) null else Intelligence.nextSeed(state(), alreadySeeded)?.id
    }

    private fun state() = SessionState(
        anchors = anchors.toList(),
        accepted = accepted.toList(),
        rejected = rejected.toList(),
        radioMembers = HashMap(radioMembers),
        moodLocked = _moodLocked.value,
    )

    /** a copy of the session, for the settings page's "why" view */
    fun sessionSnapshot(): SessionState = synchronized(lock) { state() }

    /**
     * Autoplay's candidates in the order REPLAY Intelligence would play them, without the ones that don't belong with
     * the session. Off, they come back as they were.
     */
    suspend fun rerank(items: List<MediaItem>, analysis: (String) -> TrackAnalysis?): List<MediaItem> {
        if (!enabled || items.isEmpty()) return items
        val session = synchronized(lock) { state() }
        val byId = items.associateBy { it.mediaId }
        // REPLAY session coherence: complete metadata only, and nothing in a script that clashes with the session's
        // own picks (a Tamil song in a Punjabi session); songs by the session's artists always fit (SessionCoherence)
        val sessionArtists = (session.anchors + session.accepted).flatMap { it.artistKeys }.toSet()
        val sessionScript = SessionCoherence.sessionScript(session.anchors)
        // REPLAY 2.0: and nothing in another language than the session's picks, when JioSaavn knows both (ArtistLanguages)
        val anchorSongs = session.anchors.takeLast(8).map { it.title to it.artists.firstOrNull().orEmpty() }
        val all = items.map { signalOf(it, analysis) }
        val languages = ArtistLanguages.resolve(context, anchorSongs + all.map { it.title to it.artists.firstOrNull().orEmpty() })
        val sessionLanguage = ArtistLanguages.sessionLanguage(anchorSongs.map { languages[ArtistLanguages.keyOf(it.second)] })
        val signals = all.filter {
            SessionCoherence.fits(it, sessionScript, sessionArtists) &&
                (it.artistKeys.any { a -> a in sessionArtists } ||
                    ArtistLanguages.fits(languages[ArtistLanguages.keyOf(it.artists.firstOrNull().orEmpty())], sessionLanguage))
        }
        val taste = taste()
        var ranked = Intelligence.rerank(signals, session, taste, continuity, diversity)
        if (ranked.isEmpty()) {
            emptyStreak++
            // twice nothing in a row: rather than let the music stop, the closest songs come through (never disliked
            // ones); REPLAY: only songs from the session's own radios or by its artists, never just any recent song
            val radioIds = session.radioMembers.values.flatten().toSet()
            val close = if (session.anchors.isEmpty()) signals else signals.filter { it.id in radioIds || it.artistKeys.any { a -> a in sessionArtists } }
            if (emptyStreak >= 2) ranked = Intelligence.rerank(close, session, taste, Continuity.Discover, diversity).take(5)
        } else {
            emptyStreak = 0
        }
        Timber.tag(Tag).d("autoplay %d -> %d (%s)", items.size, ranked.size, continuity)
        return ranked.mapNotNull { byId[it.track.id] }
    }

    /**
     * A song radio's songs ([items], from the catalogue's radio for [seedTitle] by [seedArtist]) without the ones in
     * another language than the song it was started from, when JioSaavn knows both: tapping a Punjabi song plays a
     * Punjabi radio even when the catalogue's radio drifts into Hindi or English. Songs by the seed's artist always
     * stay, an unknown language never keeps a song out, and if too little would be left the radio stays as it was.
     */
    suspend fun sameLanguageAs(seedTitle: String, seedArtist: String, items: List<MediaItem>, keepFirst: Int = 0): List<MediaItem> {
        if (!enabled || items.size <= keepFirst || seedArtist.isBlank()) return items
        val head = items.take(keepFirst)
        val rest = items.drop(keepFirst)
        val pairs = rest.map { signalOf(it) }.map { it.title to it.artists.firstOrNull().orEmpty() }
        val languages = ArtistLanguages.resolve(context, listOf(seedTitle to seedArtist) + pairs)
        val seedKey = ArtistLanguages.keyOf(seedArtist)
        val seedLanguage = languages[seedKey] ?: return items
        val kept = rest.filterIndexed { i, _ ->
            val artist = ArtistLanguages.keyOf(pairs[i].second)
            artist == seedKey || ArtistLanguages.fits(languages[artist], seedLanguage)
        }
        Timber.tag(Tag).d("radio language %s: %d -> %d", seedLanguage, rest.size, kept.size)
        return if (kept.size >= minOf(5, rest.size)) head + kept else items
    }

    // ---- taste --------------------------------------------------------------------------------------

    @Volatile private var tasteCache: Pair<Long, Taste>? = null
    private val tasteMutex = Mutex()

    /** what the play history says, worked out at most every ten minutes, off the main thread */
    suspend fun taste(): Taste = tasteMutex.withLock {
        tasteCache?.let { (at, t) -> if (System.currentTimeMillis() - at < TasteTtlMs) return@withLock t }
        val built = withContext(Dispatchers.IO) { runCatching { buildTaste() }.getOrElse { Timber.tag(Tag).w(it); Taste() } }
        tasteCache = System.currentTimeMillis() to built
        built
    }

    private fun buildTaste(): Taste {
        val db = database.openHelper.readableDatabase
        val now = System.currentTimeMillis()
        val plays = ArrayList<Triple<String, Long, Float>>()
        val sittings = ArrayList<Pair<Long, List<String>>>()
        val lastPlayed = HashMap<String, Float>()
        // the last 3000 plays with their artists; timestamps are stored as epoch millis by Room's converter
        db.query(
            "SELECT e.songId, e.timestamp, e.playTime, GROUP_CONCAT(a.name, '\u001F') FROM event e " +
                "LEFT JOIN song_artist_map m ON m.songId = e.songId LEFT JOIN artist a ON a.id = m.artistId " +
                "GROUP BY e.id ORDER BY e.timestamp DESC LIMIT 3000",
        ).use { c ->
            while (c.moveToNext()) {
                val songId = c.getString(0) ?: continue
                val at = c.getLong(1)
                val ms = c.getLong(2)
                val artists = c.getString(3)?.split('\u001F').orEmpty()
                val daysAgo = ((now - at) / 86_400_000f).coerceAtLeast(0f)
                artists.forEach { plays += Triple(it, ms, daysAgo) }
                sittings += at to artists
                if (songId !in lastPlayed) lastPlayed[songId] = ((now - at) / 3_600_000f).coerceAtLeast(0f)
            }
        }
        // liked songs and saved artists count as listening too
        db.query(
            "SELECT a.name FROM song s JOIN song_artist_map m ON m.songId = s.id JOIN artist a ON a.id = m.artistId WHERE s.liked = 1 " +
                "UNION ALL SELECT name FROM artist WHERE bookmarkedAt IS NOT NULL",
        ).use { c -> while (c.moveToNext()) c.getString(0)?.let { plays += Triple(it, LikeWeightMs, 7f) } }
        return Taste(
            artistAffinity = Intelligence.affinityFrom(plays),
            artistLinks = Intelligence.linksFrom(sittings),
            dislikedSongs = NotRecommended.songs,
            dislikedArtists = _dislikedArtists.value,
            hoursSincePlayed = lastPlayed,
            boosted = _boosted.value,
        )
    }

    /** a fresh look at the history next time (after an import, say) */
    fun forgetTaste() { tasteCache = null }

    // ---- helpers ------------------------------------------------------------------------------------

    fun signalOf(item: MediaItem, analysis: ((String) -> TrackAnalysis?)? = null): TrackSignal {
        val meta = item.metadata
        val artists = meta?.artists?.map { it.name }?.filter { it.isNotBlank() }
            ?: listOfNotNull(item.mediaMetadata.artist?.toString())
        val a = analysis?.invoke(item.mediaId)
        return TrackSignal(
            id = item.mediaId,
            title = meta?.title ?: item.mediaMetadata.title?.toString().orEmpty(),
            artists = artists,
            energy = a?.vibe?.energy,
            bpm = a?.takeIf { it.isBeatReliable }?.bpm,
        )
    }

    private fun <T> trim(deque: ArrayDeque<T>, max: Int) { while (deque.size > max) deque.removeFirst() }

    private companion object {
        const val Tag = "ReplayIntelligence"
        const val FeedbackPrefs = "replay_intel"
        const val KeyArtists = "disliked_artists"
        const val KeyBoosted = "boosted"
        const val MaxAnchors = 12
        const val MaxAccepted = 20
        const val MaxRejected = 20
        const val SessionGapMs = 30 * 60_000L
        const val TasteTtlMs = 10 * 60_000L
        // a liked song or saved artist counts like about four minutes of listening a week ago
        const val LikeWeightMs = 240_000L
    }
}

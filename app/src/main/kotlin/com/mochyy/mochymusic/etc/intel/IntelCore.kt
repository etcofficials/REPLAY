// IntelCore.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.intel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * REPLAY Intelligence, the core: plain Kotlin with no Android in it, so every rule here is unit-tested
 * (app/src/test/.../etc/intel). It works only from data REPLAY really has about a song: its artists, which radios it
 * came back in, the listening history and feedback on this phone, and, when Mochy's audio analysis has looked at the
 * song, its measured energy and tempo. It invents nothing: a signal that's missing simply doesn't count.
 */

/** what REPLAY knows about one song */
data class TrackSignal(
    val id: String,
    val title: String,
    /** the song's artists, as names compared without case */
    val artists: List<String>,
    /** 0..1 loudness/energy from Mochy's audio analysis, when the song has been analysed */
    val energy: Float? = null,
    /** beats per minute from the same analysis, when it's confident */
    val bpm: Float? = null,
) {
    val artistKeys: List<String> = artists.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
}

/** how closely autoplay keeps to the session */
enum class Continuity {
    /** only songs with clear evidence they belong with the session */
    Strict,
    /** the session first, close relatives allowed */
    Balanced,
    /** related genres and new artists welcome, never what was rejected */
    Discover,
}

/** the listening session autoplay continues */
class SessionState(
    /** songs the person chose themselves (or liked, or asked "more like this" of): the session's identity */
    val anchors: List<TrackSignal>,
    /** autoplay songs listened to most of the way: they belong too, more softly */
    val accepted: List<TrackSignal> = emptyList(),
    /** autoplay songs skipped early */
    val rejected: List<TrackSignal> = emptyList(),
    /** which songs each anchor's radio came back with (anchor id -> song ids) */
    val radioMembers: Map<String, Set<String>> = emptyMap(),
    /** "keep this mood": the session doesn't drift, whatever the setting */
    val moodLocked: Boolean = false,
) {
    /** artist -> weight in the session: anchors count 1, accepted songs 0.6 */
    val artistWeights: Map<String, Float> by lazy {
        val weights = HashMap<String, Float>()
        anchors.forEach { t -> t.artistKeys.forEach { weights[it] = (weights[it] ?: 0f) + 1f } }
        accepted.forEach { t -> t.artistKeys.forEach { weights[it] = (weights[it] ?: 0f) + 0.6f } }
        weights
    }

    /** artists skipped twice or more this session */
    val rejectedArtists: Set<String> by lazy {
        rejected.flatMap { it.artistKeys }.groupingBy { it }.eachCount().filterValues { it >= 2 }.keys
    }

    val meanEnergy: Float? by lazy { (anchors + accepted).mapNotNull { it.energy }.takeIf { it.isNotEmpty() }?.average()?.toFloat() }
    val meanBpm: Float? by lazy { (anchors + accepted).mapNotNull { it.bpm }.takeIf { it.isNotEmpty() }?.average()?.toFloat() }
}

/** what the history and feedback on this phone say about the person's taste */
class Taste(
    /** artist -> 0..1, how much they listen to it (recent listening counts more) */
    val artistAffinity: Map<String, Float> = emptyMap(),
    /** artist -> artists it was listened to alongside in the same sittings */
    val artistLinks: Map<String, Set<String>> = emptyMap(),
    val dislikedSongs: Set<String> = emptySet(),
    val dislikedArtists: Set<String> = emptySet(),
    /** song id -> hours since it was last played */
    val hoursSincePlayed: Map<String, Float> = emptyMap(),
    /** songs asked "more like this" of */
    val boosted: Set<String> = emptySet(),
)

/** a candidate with its score and why */
data class Scored(val track: TrackSignal, val score: Float, val related: Boolean, val excluded: Boolean, val reasons: List<String>)

object Intelligence {

    fun score(c: TrackSignal, session: SessionState, taste: Taste): Scored {
        val reasons = mutableListOf<String>()
        val excluded = c.id in taste.dislikedSongs || c.artistKeys.any { it in taste.dislikedArtists }
        if (excluded) reasons += "you asked not to hear it"

        val weights = session.artistWeights
        val artistMatch = if (c.artistKeys.any { it in weights }) 1f else 0f
        if (artistMatch > 0f) reasons += "an artist in this session"

        val sessionArtists = weights.keys
        val linked = c.artistKeys.any { a -> sessionArtists.any { s -> a in taste.artistLinks[s].orEmpty() || s in taste.artistLinks[a].orEmpty() } }
        val linkMatch = if (linked && artistMatch == 0f) 1f else 0f
        if (linkMatch > 0f) reasons += "an artist you play alongside this session's"

        val anchorIds = session.anchors.map { it.id }.toSet()
        val anchorRadios = session.radioMembers.filterKeys { it in anchorIds }
        val radioOverlap = if (anchorRadios.isEmpty()) 0f else anchorRadios.values.count { c.id in it }.toFloat() / anchorRadios.size
        if (radioOverlap > 0f) reasons += "in the radio of a song you chose"

        val affinity = c.artistKeys.maxOfOrNull { taste.artistAffinity[it] ?: 0f } ?: 0f

        // energy and tempo only when both sides were really measured
        val energyFit = run {
            val mean = session.meanEnergy ?: return@run null
            val e = c.energy ?: return@run null
            (1f - abs(e - mean) / 0.5f).coerceIn(0f, 1f)
        }
        val bpmFit = run {
            val mean = session.meanBpm ?: return@run null
            val b = c.bpm ?: return@run null
            // half and double time count as the same feel
            val ratio = listOf(b / mean, b * 2f / mean, b / 2f / mean).minByOrNull { abs(it - 1f) }!!
            (1f - abs(ratio - 1f) / 0.2f).coerceIn(0f, 1f)
        }
        val sound = listOfNotNull(energyFit, bpmFit).takeIf { it.isNotEmpty() }?.average()?.toFloat()

        var score = if (sound != null) {
            0.32f * radioOverlap + 0.24f * artistMatch + 0.14f * linkMatch + 0.14f * affinity + 0.16f * sound
        } else {
            // without measured sound its weight goes to the other signals, in proportion
            (0.32f * radioOverlap + 0.24f * artistMatch + 0.14f * linkMatch + 0.14f * affinity) / 0.84f
        }
        if (sound != null && sound < 0.25f) reasons += "a very different energy"
        if (c.id in taste.boosted) score += 0.15f
        if (c.artistKeys.any { it in session.rejectedArtists }) {
            score -= 0.4f
            reasons += "an artist skipped this session"
        }
        taste.hoursSincePlayed[c.id]?.let { hours ->
            if (hours < 6f) {
                score -= 0.3f * (1f - hours / 6f)
                reasons += "played recently"
            }
        }
        val related = radioOverlap > 0f || artistMatch > 0f || linkMatch > 0f
        return Scored(c, score.coerceIn(-1f, 1.2f), related, excluded, reasons)
    }

    /**
     * The candidates autoplay may line up, best first. Excluded songs never come back. Strict (or a locked mood) keeps
     * only songs with evidence they belong with the session; Balanced also lets in strong scorers; Discover keeps
     * everything not excluded or clearly rejected. [diversity] 0..1 is how much the order avoids the same artist twice
     * running and caps any one artist in a batch.
     */
    fun rerank(candidates: List<TrackSignal>, session: SessionState, taste: Taste, mode: Continuity, diversity: Float = 0.5f): List<Scored> {
        val effective = if (session.moodLocked) Continuity.Strict else mode
        val seen = HashSet<String>()
        val scored = candidates.filter { seen.add(it.id) }.map { score(it, session, taste) }.filter { !it.excluded }
        // a session with nothing to compare against (no anchors yet) can only rank by taste
        val noContext = session.anchors.isEmpty() && session.accepted.isEmpty()
        val allowed = scored.filter { s ->
            noContext || when (effective) {
                Continuity.Strict -> s.related && (s.reasons.none { it == "a very different energy" })
                Continuity.Balanced -> s.related || s.score >= 0.3f
                Continuity.Discover -> s.score > -0.2f
            }
        }
        return orderWithSpacing(allowed, diversity)
    }

    // best first, but the same artist twice in a row costs, and no artist takes more than its share of a batch
    private fun orderWithSpacing(items: List<Scored>, diversity: Float): List<Scored> {
        val left = items.sortedByDescending { it.score }.toMutableList()
        val out = ArrayList<Scored>(left.size)
        val perArtist = HashMap<String, Int>()
        val cap = max(2, (3 - (diversity * 2).toInt()) + if (items.size > 20) 1 else 0)
        while (left.isNotEmpty()) {
            val last = out.lastOrNull()?.track?.artistKeys.orEmpty()
            var bestIndex = 0
            var best = Float.NEGATIVE_INFINITY
            for (i in left.indices) {
                val s = left[i]
                var v = s.score
                if (s.track.artistKeys.any { it in last }) v -= 0.25f * diversity
                if (s.track.artistKeys.any { (perArtist[it] ?: 0) >= cap }) v -= 0.5f * diversity
                if (v > best) {
                    best = v
                    bestIndex = i
                }
            }
            val pick = left.removeAt(bestIndex)
            pick.track.artistKeys.forEach { perArtist[it] = (perArtist[it] ?: 0) + 1 }
            out += pick
        }
        return out
    }

    /**
     * The song to seed the next radio from: the session's own choices in turn (then songs it accepted), never an autoplay
     * song nobody chose — seeding from the last autoplay song is what made radios drift from one style into another.
     */
    fun nextSeed(session: SessionState, alreadySeeded: Set<String>): TrackSignal? =
        (session.anchors.asReversed() + session.accepted.asReversed()).firstOrNull { it.id !in alreadySeeded }
            ?: session.anchors.lastOrNull()

    /** 0..1 artist affinity from (artist, listening ms, days ago) plays: recent listening counts more, halving every 30 days */
    fun affinityFrom(plays: List<Triple<String, Long, Float>>): Map<String, Float> {
        val totals = HashMap<String, Double>()
        for ((artist, ms, daysAgo) in plays) {
            val key = artist.trim().lowercase()
            if (key.isEmpty() || ms <= 0) continue
            val weight = Math.pow(0.5, (daysAgo / 30.0).coerceAtLeast(0.0))
            totals[key] = (totals[key] ?: 0.0) + ms * weight
        }
        val top = totals.values.maxOrNull() ?: return emptyMap()
        return totals.mapValues { (it.value / top).toFloat() }
    }

    /**
     * Artists listened to together: plays (time ms, artists) grouped into sittings that break after [gapMs] of silence;
     * two artists are linked when they share at least [minShared] sittings.
     */
    fun linksFrom(plays: List<Pair<Long, List<String>>>, gapMs: Long = 30 * 60_000L, minShared: Int = 2): Map<String, Set<String>> {
        val sorted = plays.sortedBy { it.first }
        val pairCounts = HashMap<Pair<String, String>, Int>()
        var sitting = HashSet<String>()
        var lastAt = Long.MIN_VALUE
        fun close() {
            val list = sitting.toList().sorted()
            for (i in list.indices) for (j in i + 1 until list.size) {
                val pair = list[i] to list[j]
                pairCounts[pair] = (pairCounts[pair] ?: 0) + 1
            }
            sitting = HashSet()
        }
        for ((at, artists) in sorted) {
            if (lastAt != Long.MIN_VALUE && at - lastAt > gapMs) close()
            artists.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.forEach { sitting += it }
            lastAt = at
        }
        close()
        val links = HashMap<String, MutableSet<String>>()
        for ((pair, count) in pairCounts) if (count >= minShared) {
            links.getOrPut(pair.first) { HashSet() } += pair.second
            links.getOrPut(pair.second) { HashSet() } += pair.first
        }
        return links
    }

    /** how a mix spreads over a list: no artist more than [maxPerArtist] times, keeping the given order otherwise */
    fun capArtists(tracks: List<TrackSignal>, maxPerArtist: Int): List<TrackSignal> {
        val counts = HashMap<String, Int>()
        return tracks.filter { t ->
            val ok = t.artistKeys.all { (counts[it] ?: 0) < maxPerArtist }
            if (ok) t.artistKeys.forEach { counts[it] = (counts[it] ?: 0) + 1 }
            ok
        }
    }

    internal fun clamp01(v: Float) = min(1f, max(0f, v))
}

package com.etclabs.replay.desktop

import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.desktop.data.MixBook
import com.etclabs.replay.desktop.data.Settings
import com.etclabs.replay.desktop.data.Song
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.media.Search
import com.etclabs.replay.intel.Languages
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// REPLAY 2.0 live checks of the real Windows app code against the real catalogue and this PC's real synced library.
// They only run when REPLAY_LIVE=1 (they need the network, yt-dlp and ffmpeg, and play audio at volume 0).
class LiveSmokeTest {
    private val live = System.getenv("REPLAY_LIVE") == "1"

    private fun log(s: String) = println("LIVE> $s")

    @Test
    fun mixesFromThisPcsRealLibrary() = runBlocking {
        if (!live) return@runBlocking
        log("library: ${Library.history.value.size} plays, ${Library.liked.value.size} liked")
        val started = System.currentTimeMillis()
        val mixes = MixBook.mixes(refresh = true)
        log("built ${mixes.size} mixes in ${(System.currentTimeMillis() - started) / 1000} s")
        assertTrue(mixes.isNotEmpty(), "mixes were made")
        assertEquals("super", mixes.first().plan.id)
        mixes.forEach { m ->
            val langs = m.tracks.groupingBy { MixBook.languages.known(it.artists.firstOrNull().orEmpty()) ?: "unknown" }.eachCount()
            log("${m.plan.title} (${m.plan.id}): ${m.tracks.size} songs, languages $langs, e.g. ${m.tracks.take(3).joinToString { it.title + " - " + it.artists.firstOrNull() }}")
            assertEquals(m.tracks.size, m.tracks.map { it.id }.toSet().size, "${m.plan.title}: each song once")
            assertTrue(m.tracks.groupBy { it.artistKey }.values.all { it.size <= 3 }, "${m.plan.title}: at most three per artist")
            if (m.plan.id.startsWith("lang:")) {
                val lang = m.plan.id.removePrefix("lang:")
                val wrong = m.tracks.filter { MixBook.languages.known(it.artists.firstOrNull().orEmpty())?.let { l -> l != lang } ?: false }
                assertTrue(wrong.isEmpty(), "${m.plan.title} holds songs in another language: ${wrong.take(5).map { it.title }}")
            }
        }
        // the same day again gives the same mixes (what makes the PC and the phone agree)
        val again = MixBook.mixes()
        assertEquals(mixes.map { it.tracks.map { t -> t.id } }, again.map { it.tracks.map { t -> t.id } })
        val gems = MixBook.gems()
        log("Forgotten Gems: ${gems.size}, e.g. ${gems.take(3).joinToString { it.track.title + " (" + it.line + ")" }}")
        val discover = MixBook.discover()
        log("Discover: ${discover.size}, e.g. ${discover.take(3).joinToString { it.title }}")
    }

    @Test
    fun playbackRecoversFromABrokenStreamInsteadOfSkipping() = runBlocking {
        if (!live) return@runBlocking
        val volume = Settings.getFloat("volume", 0.8f)
        try {
            Player.setVolume(0f)
            val songs = Search.songs("Brown Munde AP Dhillon").take(3)
            log("search: ${songs.map { it.title }}")
            assertTrue(songs.size >= 2)
            // a cold start: how long until sound, with no stream address known yet
            streamCache().clear()
            val t0 = System.currentTimeMillis()
            Player.play(songs.take(2), 0, "test")
            waitFor(60_000) { !Player.buffering.value && Player.positionMs.value > 0 }
            log("cold start to first sound: ${System.currentTimeMillis() - t0} ms")
            // while it plays, the next song's address is fetched ahead
            delay(9_000)
            val t1 = System.currentTimeMillis()
            Player.next()
            waitFor(60_000) { Player.index.value == 1 && !Player.buffering.value && Player.positionMs.value > 0 }
            log("next song (address fetched ahead) to first sound: ${System.currentTimeMillis() - t1} ms")

            // a broken stream: the song's cached address is replaced by one that fails at once
            val song = songs[2]
            breakCachedAddress(song)
            Player.play(listOf(song), 0, "broken stream test")
            waitFor(90_000) { Player.positionMs.value > 3_000 }
            log("broken address: still on '${Player.current?.title}', index ${Player.index.value}, at ${Player.positionMs.value} ms, error ${Player.error.value}")
            assertEquals(song.id, Player.current?.id, "the same song kept playing (no skip)")
            assertEquals(0, Player.index.value)

            // a seek far past the end stays inside the song and doesn't move on
            val length = (Player.current?.duration ?: 0) * 1000L
            log("length now known from the stream: $length ms")
            assertTrue(length > 0, "the song's length was filled in")
            Player.seekTo(length + 60_000)
            delay(6_000)
            log("after seeking past the end: '${Player.current?.title}' at ${Player.positionMs.value} ms of $length")
            assertTrue(Player.positionMs.value <= length, "the seek stayed inside the song")
            assertEquals(song.id, Player.current?.id, "seeking past the end never skips")
        } finally {
            Player.shutdown()
            Player.setVolume(volume)
        }
    }

    @Test
    fun aSongRadioKeepsTheSongsLanguage() = runBlocking {
        if (!live) return@runBlocking
        val volume = Settings.getFloat("volume", 0.8f)
        try {
            Player.setVolume(0f)
            val seed = Search.songs("Brown Munde AP Dhillon").first()
            Player.playSongRadio(seed)
            waitFor(60_000) { Player.queue.value.size > 5 }
            val q = Player.queue.value
            val langs = q.groupingBy { MixBook.languages.known(it.artists.firstOrNull()?.second.orEmpty()) ?: "unknown" }.eachCount()
            log("radio for '${seed.title}': ${q.size} songs, languages $langs, context ${Player.context.value}")
            val seedLang = MixBook.languages.known(seed.artists.first().second)
            if (seedLang != null) assertTrue(q.none { s -> MixBook.languages.known(s.artists.firstOrNull()?.second.orEmpty())?.let { it != seedLang } ?: false }, "only $seedLang songs (or unknown)")
            // a song added by hand goes ahead of the radio and is marked as the listener's
            val extra = Search.songs("Kesariya Arijit").first()
            Player.addToQueue(extra)
            assertTrue(extra.id in Player.manual.value)
        } finally {
            Player.shutdown()
            Player.setVolume(volume)
        }
    }

    private suspend fun waitFor(ms: Long, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!ok() && System.currentTimeMillis() < end) delay(250)
    }

    @Suppress("UNCHECKED_CAST")
    private fun streamCache(): MutableMap<String, Pair<String, Long>> =
        Player::class.java.getDeclaredField("streamCache").apply { isAccessible = true }.get(Player) as MutableMap<String, Pair<String, Long>>

    private fun breakCachedAddress(song: Song) {
        streamCache()[song.id] = "https://rr1---sn-invalid.googlevideo.com/videoplayback?expire=1" to System.currentTimeMillis()
    }

    init { Languages.keyOf("") }
}

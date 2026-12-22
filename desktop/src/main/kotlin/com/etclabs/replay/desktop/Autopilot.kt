// Autopilot.kt
// REPLAY for Windows (ETC LABS). REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.desktop

import com.etclabs.replay.desktop.data.Collections
import com.etclabs.replay.desktop.media.Player
import com.etclabs.replay.desktop.ui.AppState
import com.etclabs.replay.desktop.ui.Page
import com.etclabs.replay.desktop.ui.SongDetails
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * REPLAY's test run for Windows, only when REPLAY_AUTOPILOT names a folder (never in normal use). It goes through the
 * app the way a person would (Home, Search, a mood, playing, Now Playing, Lyrics, a song's page, seeking, skipping,
 * Settings), and writes what happened and how long it took, with the process's CPU and memory, and a picture of the
 * window (the REPLAY window only) at each step. It moves no mouse and presses no keys. Plays aren't recorded.
 */
object Autopilot {
    val folder: File? = System.getenv("REPLAY_AUTOPILOT")?.let(::File)
    val on: Boolean get() = folder != null
    private val log = StringBuilder()
    private val started = System.currentTimeMillis()

    private fun line(s: String) {
        val l = "%7.1fs  %s".format((System.currentTimeMillis() - started) / 1000.0, s)
        println("AUTOPILOT> $l"); log.appendLine(l)
        runCatching { folder!!.mkdirs(); File(folder, "autopilot.log").writeText(log.toString()) }
    }

    private fun memMb(): Long { val r = Runtime.getRuntime(); return (r.totalMemory() - r.freeMemory()) / (1024 * 1024) }

    /** this process's CPU over [ms], as a share of one core */
    private suspend fun cpu(ms: Long): Double {
        // from java.base only: the installed app's trimmed Java has no java.management, and this object is touched at
        // every start (to ask whether the test run is on)
        fun cpuNs() = ProcessHandle.current().info().totalCpuDuration().map { it.toNanos() }.orElse(0L)
        val a = cpuNs(); delay(ms); val b = cpuNs()
        return (b - a) / 1e6 / ms * 100.0
    }

    private fun shot(window: java.awt.Window, name: String) = runCatching {
        val r = java.awt.Rectangle(window.locationOnScreen, window.size)
        val img = java.awt.Robot().createScreenCapture(r)
        javax.imageio.ImageIO.write(img, "png", File(folder, "$name.png"))
    }

    private suspend fun waitFor(timeoutMs: Long, ok: () -> Boolean): Long? {
        val t0 = System.currentTimeMillis()
        return withTimeoutOrNull(timeoutMs) { while (!ok()) delay(100); System.currentTimeMillis() - t0 }
    }

    suspend fun run(state: AppState, window: java.awt.Window, quit: () -> Unit) {
        val f = folder ?: return
        f.mkdirs()
        line("start; heap in use ${memMb()} MB")
        delay(3_000); shot(window, "01-home-start")
        delay(37_000); shot(window, "02-home-settled")
        line("Home idle: %.1f%% of a core, heap ${memMb()} MB".format(cpu(20_000)))

        state.go(Page.Search); delay(6_000); shot(window, "03-search")
        line("Search idle: %.1f%% of a core".format(cpu(10_000)))

        // a mood, the way Home's mood chips open one
        val spec = Collections.mood(com.etclabs.replay.intel.Mood.Chill)
        Collections.show(spec); state.go(Page.Mix)
        delay(1_500); shot(window, "04-mood-making")
        val made = waitFor(180_000) { Collections.state(spec.key).value !is Collections.State.Making }
        val st = Collections.state(spec.key).value
        line("Chill mood: " + when (st) {
            is Collections.State.Ready -> "${st.songs.size} songs in ${made}ms"
            is Collections.State.Failed -> "FAILED: ${st.reason}"
            else -> "still making after 180 s"
        })
        shot(window, "05-mood-ready")
        // leaving the page while a mood is made must not cancel it
        val spec2 = Collections.mood(com.etclabs.replay.intel.Mood.Energy)
        Collections.show(spec2); state.go(Page.Mix); delay(1_000); state.go(Page.Home); delay(2_000); state.go(Page.Mix)
        val made2 = waitFor(180_000) { Collections.state(spec2.key).value !is Collections.State.Making }
        line("Energy mood (left the page while it was made): " + when (val s2 = Collections.state(spec2.key).value) {
            is Collections.State.Ready -> "${s2.songs.size} songs in ${made2}ms"
            is Collections.State.Failed -> "FAILED: ${s2.reason}"
            else -> "still making"
        })

        // play the mood from its first song: time to the first sound
        val songs = (st as? Collections.State.Ready)?.songs.orEmpty()
        if (songs.isNotEmpty()) {
            val t0 = System.currentTimeMillis()
            Player.play(songs, 0, spec.title)
            val firstAudio = waitFor(60_000) { Player.playing.value && Player.positionMs.value > 300 }
            line("first song '${songs[0].title}': sound after ${firstAudio ?: "over 60000"}ms (pressed at ${t0 - started}ms)")
            delay(4_000); shot(window, "06-playing-mix")
            line("playing on the mood page: %.1f%% of a core, heap ${memMb()} MB".format(cpu(15_000)))

            state.go(Page.NowPlaying); delay(5_000); shot(window, "07-now-playing")
            line("playing on Now Playing: %.1f%% of a core".format(cpu(15_000)))

            state.go(Page.Lyrics); delay(6_000); shot(window, "08-lyrics")
            line("playing on Lyrics: %.1f%% of a core".format(cpu(10_000)))

            Player.current?.let { SongDetails.open(it) }; delay(9_000); shot(window, "09-song-page")

            // seeking
            Player.seekTo(60_000)
            val seeked = waitFor(15_000) { Player.positionMs.value in 60_000..70_000 && Player.playing.value }
            line("seek to 1:00: ${if (seeked != null) "playing at ${Player.positionMs.value / 1000}s after ${seeked}ms" else "FAILED (position ${Player.positionMs.value / 1000}s)"}")

            // the next song
            val nextUp = Player.queue.value.getOrNull(Player.index.value + 1)
            line("before skipping: next song looked up ahead = ${nextUp?.let { Player.isResolved(it.id) }}; last lookup took ${Player.lastLookupMs}ms")
            val before = Player.current?.id
            val t1 = System.currentTimeMillis()
            Player.next()
            val nextAudio = waitFor(60_000) { Player.current?.id != before && Player.playing.value && Player.positionMs.value > 300 }
            line("next song '${Player.current?.title}': sound after ${nextAudio ?: "over 60000"}ms")
            line("Up Next after the move: ${Player.queue.value.size - Player.index.value - 1} songs waiting")

            state.go(Page.Home); delay(8_000); shot(window, "10-home-playing")
            line("playing on Home: %.1f%% of a core, heap ${memMb()} MB".format(cpu(20_000)))
            Player.pause(); delay(1_000)
            line("paused: position ${Player.positionMs.value / 1000}s")
        } else line("no songs to play (the mood didn't come back)")

        state.go(Page.Settings); delay(3_000); shot(window, "11-settings")
        state.openArtist = Player.current?.artists?.firstOrNull()?.second ?: "Arijit Singh"; state.go(Page.Artist); delay(10_000); shot(window, "12-artist")
        state.go(Page.Library); delay(3_000); shot(window, "13-library")
        state.go(Page.Home); delay(5_000)
        line("Home idle at the end: %.1f%% of a core, heap ${memMb()} MB".format(cpu(20_000)))
        line("done")
        quit()
    }
}

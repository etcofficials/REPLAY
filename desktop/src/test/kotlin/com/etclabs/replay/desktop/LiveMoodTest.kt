package com.etclabs.replay.desktop

import com.etclabs.replay.desktop.data.MixBook
import com.etclabs.replay.desktop.data.Library
import com.etclabs.replay.intel.KeyValueStore
import com.etclabs.replay.intel.Mood
import com.etclabs.replay.intel.MixLibrary
import com.etclabs.replay.intel.Profile
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test

// Browse by Mood against the real catalogue (REPLAY_LIVE=1 only): every mood for a brand-new listener and for this PC's
// own listening (read from the synced library; everything the test makes is kept in memory, nothing is written to this
// PC's REPLAY files). Each mood's size, time and failure are recorded as they happen.
class LiveMoodTest {
    private val live = System.getenv("REPLAY_LIVE") == "1"

    private class MemoryStore : KeyValueStore {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun put(values: Map<String, String?>) = values.forEach { (k, v) -> if (v == null) m.remove(k) else m[k] = v }
    }

    @Test
    fun everyMoodForNewAndExistingListeners() = runBlocking {
        if (!live) return@runBlocking
        val out = StringBuilder("# Browse by Mood, ${java.time.LocalDateTime.now().withNano(0)}\n")
        fun line(s: String) { println("LIVE> $s"); out.appendLine(s) }
        val engine = System.getenv("REPLAY_MOOD_ENGINE") ?: "shared"
        line("engine: $engine")
        val listeners = listOf(
            "new listener, no languages" to { Profile(emptyList(), emptyList()) },
            "this PC's listener" to { MixBook.profileForTest() },
        )
        for ((name, profile) in listeners) {
            line("\n## $name")
            val lib = MixLibrary(MixBook.DesktopCatalogue(), MixBook.languages, MemoryStore(), profile = { profile() }, account = { "live-mood-$name" })
            for (mood in Mood.entries) {
                val t0 = System.currentTimeMillis()
                val r = runCatching { if (engine == "desktop") com.etclabs.replay.desktop.data.Moods.songs(mood, lib, profile()) else lib.mood(mood) }
                val ms = System.currentTimeMillis() - t0
                r.onSuccess { list ->
                    val langs = list.groupingBy { MixBook.languages.of(it) ?: "?" }.eachCount().entries.sortedByDescending { it.value }.take(4)
                    line("${mood.name}: ${list.size} songs in ${ms / 1000.0}s, ${list.count { it.artwork != null }} with artwork, ${list.distinctBy { it.id }.size} distinct; languages $langs; e.g. ${list.take(3).joinToString { it.title + " – " + it.artists.firstOrNull() }}")
                }.onFailure { line("${mood.name}: FAILED after ${ms / 1000.0}s: ${it::class.simpleName}: ${it.message}") }
            }
        }
        File("G:/ETC-Music/build-output/testing-2.0/mood-report-$engine.md").writeText(out.toString())
    }
}

package com.etclabs.replay.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etclabs.replay.design.Art
import com.etclabs.replay.design.BlossomSky
import com.etclabs.replay.design.CategoryArt
import com.etclabs.replay.design.SceneKind
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

// Renders REPLAY's shared design (the same code both apps draw with) to PNG files for review; REPLAY_PREVIEW=1 only.
class DesignPreviewTest {
    private val on = System.getenv("REPLAY_PREVIEW") == "1"
    private val dir = File("G:/ETC-Music/build-output/design-preview").apply { mkdirs() }

    private fun render(name: String, wDp: Int, hDp: Int, scale: Float = 2.625f, content: @Composable () -> Unit) {
        val scene = ImageComposeScene((wDp * scale).toInt(), (hDp * scale).toInt(), Density(scale), content = content)
        try {
            scene.render(0)
            val img = scene.render(1_500_000_000L)
            File(dir, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally {
            scene.close()
        }
    }

    /** how long the scenes take to draw: the first frame (painting the cached layer) and later frames (only petals move) */
    @Test
    fun sceneDrawCost() {
        if (!on) return
        val page = Color(0xFF120D1C)
        val lines = StringBuilder()
        for (kind in SceneKind.entries) {
            val scene = ImageComposeScene((412 * 2.625f).toInt(), (560 * 2.625f).toInt(), Density(2.625f)) {
                Box(Modifier.fillMaxSize().background(page)) { BlossomSky(kind, null, page, true, Modifier.fillMaxSize()) }
            }
            try {
                val t0 = System.nanoTime(); scene.render(0); val first = (System.nanoTime() - t0) / 1e6
                repeat(10) { scene.render(it * 16_666_667L) }
                val n = 120
                val t1 = System.nanoTime()
                for (i in 0 until n) scene.render((20 + i) * 16_666_667L)
                val per = (System.nanoTime() - t1) / 1e6 / n
                lines.appendLine("$kind scene (1081x1470 px, CPU raster on this PC): first frame ${"%.1f".format(first)} ms, each animated frame ${"%.2f".format(per)} ms")
            } finally { scene.close() }
        }
        File(dir, "timings.txt").writeText(lines.toString())
        println(lines)
    }

    @Test
    fun songAtmospheres() {
        if (!on) return
        val cases = listOf(
            "pink" to com.etclabs.replay.design.SongColours(Color(0xFFE07BB0), Color(0xFF9A7BE0), Color(0xFF2A1430)),
            "blue" to com.etclabs.replay.design.SongColours(Color(0xFF3F8FE0), Color(0xFF52C9D9), Color(0xFF0E1A33)),
            "gold" to com.etclabs.replay.design.SongColours(Color(0xFFE8A23C), Color(0xFFE06A3C), Color(0xFF2A1A0C)),
            "dark" to com.etclabs.replay.design.SongColours(Color(0xFF555566), Color(0xFF6E6E80), Color(0xFF0C0C10)),
        )
        for ((name, c) in cases) for (v in com.etclabs.replay.design.Vista.entries) {
            render("atmos-${v.name.lowercase()}-$name", 412, 520, 2f) {
                Box(Modifier.fillMaxSize().background(c.page)) {
                    com.etclabs.replay.design.SongAtmosphere(c, v, false, Modifier.fillMaxSize(), artwork = {
                        // a stand-in for the tiny stretched artwork: the song's two colours side by side
                        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(c.primary, c.secondary, c.deep))))
                    })
                    Column(Modifier.padding(start = 22.dp, top = 120.dp)) {
                        Text("Good Evening,", color = Color.White.copy(alpha = 0.85f), fontSize = 22.sp)
                        Text("etcofficials", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    @Test
    fun scenesAndArtwork() {
        if (!on) return
        val page = Color(0xFF120D1C)
        render("home-scene", 412, 560) { Box(Modifier.fillMaxSize().background(page)) { BlossomSky(SceneKind.Home, null, page, false, Modifier.fillMaxSize()) } }
        render("search-scene", 412, 560) { Box(Modifier.fillMaxSize().background(page)) { BlossomSky(SceneKind.Search, null, page, false, Modifier.fillMaxSize()) } }
        render("home-scene-tinted", 412, 560) { Box(Modifier.fillMaxSize().background(page)) { BlossomSky(SceneKind.Home, Color(0xFF3FA7D6), page, false, Modifier.fillMaxSize()) } }
        val arts = Art.entries
        render("category-art", 412, 120 + (arts.size / 3 + 1) * 150, 2f) {
            Column(Modifier.fillMaxSize().background(page).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                arts.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { a ->
                            Box(Modifier.size(120.dp, 138.dp).clip(RoundedCornerShape(18.dp)), contentAlignment = Alignment.BottomStart) {
                                CategoryArt(a, Modifier.fillMaxSize())
                                Text(a.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

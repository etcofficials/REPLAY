package com.mochyy.mochymusic.etc

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.mochyy.mochymusic.etc.perf.MotionLevel
import com.mochyy.mochymusic.etc.theme.SongThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// ETC Labs: the song-based theme engine (palette from the cover colour, readable, calm for greys, slow to arrive)
class SongThemeTest {
    private fun hueOf(c: Color): Float {
        return hslOf(c)[0]
    }

    // plain maths (android's ColorUtils isn't available in unit tests)
    private fun hslOf(c: Color): FloatArray {
        val r = c.red; val g = c.green; val b = c.blue
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val l = (max + min) / 2f; val d = max - min
        if (d == 0f) return floatArrayOf(0f, 0f, l)
        val s = d / (1f - kotlin.math.abs(2f * l - 1f))
        val h = when (max) { r -> ((g - b) / d) % 6f; g -> (b - r) / d + 2f; else -> (r - g) / d + 4f } * 60f
        return floatArrayOf((h + 360f) % 360f, s, l)
    }

    private fun near(a: Float, b: Float, tol: Float): Boolean = minOf((a - b + 360f) % 360f, (b - a + 360f) % 360f) <= tol

    @Test
    fun aBlueCoverGivesBlueAndNeighbouringHues() {
        val t = SongThemes.of(Color(0xFF2B6FD6))
        assertTrue("primary stays in the cover's hue", near(hueOf(t.primary), hueOf(Color(0xFF2B6FD6)), 6f))
        assertTrue("secondary is its cooler neighbour (cyan side)", near(hueOf(t.secondary), hueOf(Color(0xFF2B6FD6)) - 30f, 8f))
    }

    @Test
    fun aRedCoverStaysWarm() {
        val t = SongThemes.of(Color(0xFFC8202F))
        assertTrue(near(hueOf(t.primary), hueOf(Color(0xFFC8202F)), 6f))
        assertTrue("its neighbours are crimson to warm orange, not blue", listOf(t.secondary, t.tertiary).all { hueOf(it) < 70f || hueOf(it) > 320f })
    }

    @Test
    fun everyAccentIsReadableOnTheDarkBase() {
        val base = Color(0xFF0B0A10)
        listOf(0xFF2B6FD6, 0xFFC8202F, 0xFF22A06B, 0xFFE0B020, 0xFF8E3FD0, 0xFFE0509A, 0xFF101010, 0xFFFFFFFF, 0xFF808080).forEach { seed ->
            val t = SongThemes.of(Color(seed))
            listOf(t.primary, t.secondary, t.tertiary).forEach {
                assertTrue("contrast of $it for seed $seed", SongThemes.contrast(it, base) >= 4.5)
            }
        }
    }

    @Test
    fun aGreyOrBlackCoverIsCalmNotInventedColour() {
        for (seed in listOf(0xFF808080, 0xFF111111, 0xFFFFFFFF)) {
            val hsl = hslOf(SongThemes.of(Color(seed)).primary)
            assertTrue("low saturation for seed $seed", hsl[1] <= 0.15f)
        }
    }

    @Test
    fun theDarkBaseStaysDark() {
        listOf(0xFF2B6FD6, 0xFFE0B020, 0xFFFFFFFF).forEach { assertTrue(SongThemes.contrast(Color.White, SongThemes.of(Color(it)).deep) > 12.0) }
    }

    @Test
    fun theSameCoverIsCalculatedOnce() {
        assertSame(SongThemes.of(Color(0xFF2B6FD6)), SongThemes.of(Color(0xFF2B6FD6)))
    }

    @Test
    fun colourChangesAreSlowAndStopUnderMinimalMotion() {
        assertEquals(4_500, SongThemes.transitionMs(MotionLevel.Full))
        assertTrue(SongThemes.transitionMs(MotionLevel.Reduced) in 1..3_000)
        assertEquals(0, SongThemes.transitionMs(MotionLevel.Minimal))
    }

    @Test
    fun halfwayBetweenThemesIsHalfwayBetweenTheirColours() {
        val a = SongThemes.of(Color(0xFF2B6FD6)); val b = SongThemes.of(Color(0xFFC8202F))
        val mid = SongThemes.lerpTheme(a, b, 0.5f)
        assertEquals(androidx.compose.ui.graphics.lerp(a.primary, b.primary, 0.5f), mid.primary)
        assertEquals(a.primary, SongThemes.lerpTheme(a, b, 0f).primary)
        assertEquals(b.primary, SongThemes.lerpTheme(a, b, 1f).primary)
    }
}

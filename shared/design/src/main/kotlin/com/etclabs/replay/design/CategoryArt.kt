// CategoryArt.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.random.Random

/**
 * The illustrated subjects REPLAY's mood, genre and mix cards are painted with, all in one dusk-and-blossom style so a
 * row of them reads as one set. [forName] picks the subject for a catalogue category by its words ("Dance &
 * Electronic" is [Dance]); anything unrecognised gets a landscape coloured by its name, so every card has artwork.
 */
enum class Art {
    Chill, Focus, Commute, Sad, Romance, Party, Energy, LateNight, Happy, Rainy,
    Devotional, Country, Dance, Metal, Fields, Savanna, HipHop, Pop, Classical, Indie, Jazz, LoFi, City, Discover, Landscape;

    companion object {
        private val words = listOf(
            Chill to listOf("chill", "relax", "calm", "sleep", "mix"), Focus to listOf("focus", "study", "work"),
            Commute to listOf("commute", "travel", "drive", "road", "train"), Sad to listOf("sad", "heartbreak", "emotional"),
            Romance to listOf("romance", "romantic", "love"), Party to listOf("party", "feel good", "celebrat", "wedding"),
            Energy to listOf("workout", "energy", "gym", "power", "booster"), LateNight to listOf("night", "late"),
            Happy to listOf("happy", "good", "summer", "sunny"), Rainy to listOf("rain", "monsoon"),
            Devotional to listOf("devotional", "spiritual", "bhakti", "gospel", "religious"), Country to listOf("country", "americana", "folk"),
            Dance to listOf("dance", "electronic", "edm", "house", "club"), Metal to listOf("metal", "rock", "punk", "alternative"),
            Fields to listOf("haryanvi", "punjabi", "bhangra", "regional", "rajasthani", "bhojpuri"), Savanna to listOf("african", "afro", "reggae", "latin"),
            HipHop to listOf("hip-hop", "hip hop", "rap", "funk", "phonk", "r&b", "trap"), Pop to listOf("pop", "k-pop", "j-pop", "top", "charts"),
            Classical to listOf("classical", "instrumental", "ghazal", "sufi", "carnatic"), Indie to listOf("indie", "acoustic", "singer"),
            Jazz to listOf("jazz", "blues", "soul"), LoFi to listOf("lo-fi", "lofi", "slowed"), City to listOf("bollywood", "hindi", "english", "1990", "2000", "decade"),
            Discover to listOf("discover", "new", "fresh", "release"),
        )

        fun forName(name: String): Art {
            val n = name.lowercase()
            return words.firstOrNull { (_, ws) -> ws.any { n.contains(it) } }?.first ?: Landscape
        }
    }
}

/** a category's artwork, filling its box; [tint] (the playing song's colour) warms it slightly */
@Composable
fun CategoryArt(art: Art, modifier: Modifier = Modifier, tint: Color? = null, seed: Int = art.ordinal) {
    // painted once into a picture: a row of cards scrolls and presses without repainting any of them
    val p = androidx.compose.runtime.remember(tint) { ScenePalette(tint) }
    Box(modifier.paintedOnce { drawArt(this, art, p, seed) })
}

private fun DrawScope.skyFor(art: Art, p: ScenePalette, seed: Int, horizon: Float) {
    val night = art == Art.LateNight || art == Art.Focus || art == Art.Dance || art == Art.Jazz || art == Art.LoFi || art == Art.Sad
    if (night) {
        Paint.sky(this, listOf(0f to Color(0xFF130E26), 0.55f to lerp(p.skyTop, p.skyHigh, 0.6f), 1f to lerp(p.skyHigh, p.skyMid, 0.5f)), 0f, horizon)
        Paint.stars(this, 22, Rect(0f, 0f, size.width, horizon * 0.7f), Color.White, seed)
    } else {
        Paint.sky(this, listOf(0f to p.skyHigh, 0.45f to p.skyMid, 0.8f to p.skyLow, 1f to p.horizon), 0f, horizon)
    }
}

private fun drawArt(d: DrawScope, art: Art, p: ScenePalette, seed: Int) = with(d) {
    val w = size.width
    val h = size.height
    val ink = p.ink
    when (art) {
        Art.Chill -> {
            skyFor(art, p, seed, h * 0.75f)
            Paint.sun(this, Offset(w * 0.62f, h * 0.62f), w * 0.07f, p.sun, p.halo)
            Paint.cloud(this, Offset(w * 0.7f, h * 0.3f), w * 0.8f, h * 0.1f, p.cloudTop, p.cloudLit, seed)
            Paint.city(this, h * 0.75f, h * 0.18f, p.mid, p.lamp, seed + 1)
            drawRect(ink, Offset(0f, h * 0.75f), Size(w, h * 0.25f))
            drawRect(ink, Offset(0f, 0f), Size(w * 0.06f, h)); drawRect(ink, Offset(w * 0.94f, 0f), Size(w * 0.06f, h))
            drawRect(ink.copy(alpha = 0.9f), Offset(w * 0.47f, 0f), Size(w * 0.025f, h * 0.75f))
            Paint.listener(this, Offset(w * 0.34f, h * 1.0f), h * 0.56f, Color(0xFF1A1222), lerp(p.cloudLit, Color.White, 0.2f))
            Paint.branch(this, Offset(w * 1.05f, h * 0.02f), Offset(w * 0.55f, h * 0.14f), -0.1f, w * 0.035f, p.wood, p.petals, p.heart, seed + 2, 0.8f)
        }
        Art.Focus -> {
            skyFor(art, p, seed, h * 0.6f)
            Paint.moon(this, Offset(w * 0.75f, h * 0.2f), w * 0.06f, Color(0xFFFFF1DA), Color(0xFF1E1638))
            Paint.city(this, h * 0.6f, h * 0.2f, lerp(p.mid, p.near, 0.4f), p.lamp, seed)
            drawRect(Color(0xFF241A2E), Offset(0f, h * 0.6f), Size(w, h * 0.4f))
            for (i in 0..2) drawRect(ink, Offset(w * (0.02f + i * 0.33f), 0f), Size(w * 0.03f, h * 0.6f))
            // the desk, a lamp, books, a laptop's glow
            val lampC = Offset(w * 0.68f, h * 0.55f)
            Paint.glow(this, Offset(lampC.x, h * 0.72f), w * 0.5f, p.lamp, 1f)
            drawRect(Color(0xFF2E2030), Offset(0f, h * 0.72f), Size(w, h * 0.28f))
            drawLine(Color(0xFF120C16), Offset(w * 0.8f, h * 0.72f), Offset(w * 0.74f, h * 0.5f), strokeWidth = w * 0.02f, cap = StrokeCap.Round)
            drawLine(Color(0xFF120C16), Offset(w * 0.74f, h * 0.5f), lampC, strokeWidth = w * 0.02f, cap = StrokeCap.Round)
            drawArc(Color(0xFF120C16), 180f, 180f, true, Offset(lampC.x - w * 0.1f, lampC.y - w * 0.06f), Size(w * 0.2f, w * 0.14f))
            drawRect(Color(0xFF5B3A52), Offset(w * 0.12f, h * 0.64f), Size(w * 0.22f, h * 0.035f))
            drawRect(Color(0xFF7A4B5C), Offset(w * 0.14f, h * 0.675f), Size(w * 0.2f, h * 0.045f))
            drawRect(Color(0xFFBFD7FF).copy(alpha = 0.25f), Offset(w * 0.38f, h * 0.6f), Size(w * 0.22f, h * 0.12f))
            drawRect(Color(0xFF120C16), Offset(w * 0.36f, h * 0.715f), Size(w * 0.26f, h * 0.012f))
        }
        Art.Commute -> {
            skyFor(art, p, seed, h * 0.7f)
            Paint.sun(this, Offset(w * 0.3f, h * 0.55f), w * 0.05f, p.sun, p.halo)
            // the mountain through a train window, the carriage around it
            val m = Path().apply { moveTo(w * 0.05f, h * 0.66f); lineTo(w * 0.5f, h * 0.3f); lineTo(w * 0.95f, h * 0.66f); close() }
            drawPath(m, lerp(p.far, p.skyMid, 0.2f))
            drawPath(Path().apply { moveTo(w * 0.42f, h * 0.36f); lineTo(w * 0.5f, h * 0.3f); lineTo(w * 0.58f, h * 0.36f); lineTo(w * 0.53f, h * 0.38f); lineTo(w * 0.5f, h * 0.35f); lineTo(w * 0.46f, h * 0.38f); close() }, Color(0xFFFFF0F5))
            Paint.city(this, h * 0.72f, h * 0.12f, p.mid, p.lamp, seed)
            drawRect(p.near, Offset(0f, h * 0.72f), Size(w, h * 0.28f))
            val frame = Color(0xFF2A1F33)
            drawRect(frame, Offset(0f, 0f), Size(w, h * 0.14f)); drawRect(frame, Offset(0f, h * 0.78f), Size(w, h * 0.22f))
            drawRect(frame, Offset(0f, 0f), Size(w * 0.07f, h)); drawRect(frame, Offset(w * 0.93f, 0f), Size(w * 0.07f, h))
            for (i in 0..4) Paint.glow(this, Offset(w * (0.1f + i * 0.2f), h * 0.07f), w * 0.08f, p.lamp, 0.7f)
            drawRoundRect(lerp(frame, Color.White, 0.15f), Offset(w * 0.06f, h * 0.13f), Size(w * 0.88f, h * 0.66f), CornerRadius(w * 0.05f), style = Stroke(w * 0.02f))
        }
        Art.Sad, Art.Rainy -> {
            skyFor(Art.Sad, p, seed, h)
            Paint.city(this, h * 0.82f, h * 0.3f, Color(0xFF231A38), Color(0xFFB9C7FF), seed)
            drawRect(Color(0xFF1A1428), Offset(0f, h * 0.82f), Size(w, h * 0.18f))
            Paint.rain(this, Color(0xFFCBD6FF), seed, 90)
            for (i in 0..14) { val r = Random(seed + i); drawCircle(Color.White.copy(alpha = 0.18f), w * (0.01f + r.nextFloat() * 0.02f), Offset(w * r.nextFloat(), h * r.nextFloat())) }
            Paint.listener(this, Offset(w * 0.5f, h * 1.02f), h * 0.45f, Color(0xFF0E0A16), Color(0xFF8E9CFF))
        }
        Art.Romance -> {
            skyFor(art, p, seed, h * 0.7f)
            Paint.sun(this, Offset(w * 0.5f, h * 0.62f), w * 0.09f, p.sun, p.halo)
            Paint.water(this, h * 0.7f, h, p.near, p.mid, p.sun, w * 0.5f, seed)
            drawRect(p.ink, Offset(0f, h * 0.86f), Size(w, h * 0.14f))
            Paint.listener(this, Offset(w * 0.42f, h * 0.9f), h * 0.32f, Color(0xFF140E1C), p.cloudLit)
            Paint.listener(this, Offset(w * 0.6f, h * 0.9f), h * 0.29f, Color(0xFF140E1C), p.cloudLit)
            Paint.branch(this, Offset(-w * 0.05f, h * 0.05f), Offset(w * 0.6f, h * 0.12f), 0.1f, w * 0.035f, p.wood, p.petals, p.heart, seed, 1f)
        }
        Art.Party, Art.Dance -> {
            skyFor(Art.Dance, p, seed, h)
            val beams = listOf(Color(0xFFFF6FD8), Color(0xFF9F7BFF), Color(0xFF6FD3FF), Color(0xFFFFA6E8))
            for (i in 0 until 7) {
                val from = Offset(w * (0.1f + i * 0.13f), h * 0.95f)
                val to = Offset(w * (0.5f + (i - 3) * 0.35f), -h * 0.1f)
                drawLine(beams[i % 4].copy(alpha = 0.18f), from, to, strokeWidth = w * 0.05f, cap = StrokeCap.Round)
                drawLine(beams[i % 4].copy(alpha = 0.85f), from, to, strokeWidth = w * 0.008f, cap = StrokeCap.Round)
            }
            Paint.stars(this, 40, Rect(0f, 0f, w, h * 0.6f), Color(0xFFFFD6F2), seed)
            val rnd = Random(seed)
            for (i in 0 until 16) {
                val x = w * i / 15f
                val hh = h * (0.16f + rnd.nextFloat() * 0.1f)
                drawCircle(Color(0xFF0C0814), hh * 0.18f, Offset(x, h - hh))
                drawRoundRect(Color(0xFF0C0814), Offset(x - hh * 0.22f, h - hh * 0.85f), Size(hh * 0.44f, hh), CornerRadius(hh * 0.15f))
                if (i % 3 == 0) drawLine(Color(0xFF0C0814), Offset(x, h - hh * 0.8f), Offset(x + hh * 0.2f, h - hh * 1.3f), strokeWidth = hh * 0.1f, cap = StrokeCap.Round)
            }
        }
        Art.Energy -> {
            skyFor(Art.Happy, p, seed, h * 0.72f)
            Paint.sun(this, Offset(w * 0.68f, h * 0.5f), w * 0.08f, p.sun, Color(0xFFFF8A5C))
            Paint.ridge(this, h * 0.72f, h * 0.3f, p.mid, seed, peaks = 3)
            drawRect(p.near, Offset(0f, h * 0.72f), Size(w, h * 0.28f))
            // a runner on the ridge
            val c = Offset(w * 0.36f, h * 0.58f)
            val ink2 = Color(0xFF120C18)
            drawCircle(ink2, h * 0.03f, c)
            drawLine(ink2, Offset(c.x, c.y + h * 0.03f), Offset(c.x - h * 0.02f, c.y + h * 0.11f), strokeWidth = h * 0.025f, cap = StrokeCap.Round)
            drawLine(ink2, Offset(c.x - h * 0.02f, c.y + h * 0.11f), Offset(c.x + h * 0.04f, c.y + h * 0.17f), strokeWidth = h * 0.02f, cap = StrokeCap.Round)
            drawLine(ink2, Offset(c.x - h * 0.02f, c.y + h * 0.11f), Offset(c.x - h * 0.07f, c.y + h * 0.16f), strokeWidth = h * 0.02f, cap = StrokeCap.Round)
            drawLine(ink2, Offset(c.x, c.y + h * 0.05f), Offset(c.x + h * 0.05f, c.y + h * 0.08f), strokeWidth = h * 0.016f, cap = StrokeCap.Round)
            drawLine(ink2, Offset(c.x, c.y + h * 0.05f), Offset(c.x - h * 0.05f, c.y + h * 0.04f), strokeWidth = h * 0.016f, cap = StrokeCap.Round)
        }
        Art.LateNight, Art.LoFi, Art.Jazz -> {
            skyFor(Art.LateNight, p, seed, h * 0.8f)
            Paint.moon(this, Offset(w * 0.7f, h * 0.22f), w * 0.09f, Color(0xFFFFF1DA), Color(0xFF1B1433))
            Paint.city(this, h * 0.8f, h * 0.45f, Color(0xFF1D1530), Color(0xFFFFC98A), seed)
            drawRect(Color(0xFF120D1E), Offset(0f, h * 0.8f), Size(w, h * 0.2f))
            if (art == Art.LoFi) Paint.listener(this, Offset(w * 0.25f, h * 1.02f), h * 0.4f, Color(0xFF0B0812), Color(0xFFFFB3D9))
        }
        Art.Happy -> {
            skyFor(art, p, seed, h * 0.68f)
            Paint.sun(this, Offset(w * 0.5f, h * 0.5f), w * 0.1f, p.sun, Color(0xFFFFB07A))
            Paint.hills(this, h * 0.68f, h * 0.06f, lerp(p.far, Color(0xFF7FAE7A), 0.35f), seed)
            Paint.hills(this, h * 0.8f, h * 0.05f, lerp(p.mid, Color(0xFF4E7A4E), 0.3f), seed + 1)
            Paint.blossomBush(this, Offset(w * 0.15f, h * 0.82f), w * 0.4f, h * 0.18f, p.petals, p.heart, seed)
            Paint.blossomBush(this, Offset(w * 0.9f, h * 0.86f), w * 0.4f, h * 0.18f, p.petals, p.heart, seed + 2)
        }
        Art.Devotional -> {
            skyFor(art, p, seed, h * 0.66f)
            Paint.sun(this, Offset(w * 0.5f, h * 0.6f), w * 0.08f, p.sun, p.halo)
            Paint.water(this, h * 0.66f, h, p.near, lerp(p.mid, p.skyMid, 0.4f), p.sun, w * 0.5f, seed)
            Paint.torii(this, Offset(w * 0.5f, h * 0.8f), h * 0.42f, Color(0xFF8E2A35))
            Paint.ridge(this, h * 0.66f, h * 0.06f, p.mid, seed, peaks = 4)
        }
        Art.Country, Art.Fields -> {
            skyFor(Art.Happy, p, seed, h * 0.62f)
            Paint.sun(this, Offset(w * 0.3f, h * 0.55f), w * 0.07f, p.sun, p.halo)
            Paint.treeline(this, h * 0.62f, h * 0.035f, lerp(p.mid, Color(0xFF3E4A2E), 0.4f), seed)
            drawRect(Brush.verticalGradient(listOf(Color(0xFFC79A4E), Color(0xFF6E5222)), h * 0.62f, h), Offset(0f, h * 0.62f), Size(w, h * 0.38f))
            val rnd = Random(seed)
            repeat(120) {
                val x = w * rnd.nextFloat(); val y = h * (0.66f + rnd.nextFloat() * 0.34f); val l = h * 0.04f * (0.5f + (y / h - 0.6f) * 2f)
                drawLine(Color(0xFFFFD48A).copy(alpha = 0.55f), Offset(x, y), Offset(x + l * 0.15f, y - l), strokeWidth = 1.4f, cap = StrokeCap.Round)
            }
            if (art == Art.Fields) tractor(this, Offset(w * 0.6f, h * 0.84f), w * 0.36f) else {
                drawRect(Color(0xFF5E2A2E), Offset(w * 0.62f, h * 0.48f), Size(w * 0.22f, h * 0.16f))
                drawPath(Path().apply { moveTo(w * 0.6f, h * 0.49f); lineTo(w * 0.73f, h * 0.38f); lineTo(w * 0.86f, h * 0.49f); close() }, Color(0xFF3B1C22))
            }
        }
        Art.Metal -> {
            skyFor(Art.LateNight, p, seed, h)
            Paint.branch(this, Offset(w * 1.05f, h * 0.0f), Offset(w * 0.3f, h * 0.12f), -0.1f, w * 0.03f, p.wood, p.petals, p.heart, seed, 0.9f)
            rotate(-28f, Offset(w * 0.5f, h * 0.55f)) {
                val c = Offset(w * 0.5f, h * 0.68f)
                val body = Color(0xFFE39BC2)
                drawOval(body, Offset(c.x - w * 0.2f, c.y - h * 0.02f), Size(w * 0.4f, h * 0.26f))
                drawOval(body, Offset(c.x - w * 0.15f, c.y - h * 0.16f), Size(w * 0.3f, h * 0.2f))
                drawCircle(Color(0xFF2A1A2A), w * 0.05f, Offset(c.x, c.y + h * 0.02f))
                drawRect(Color(0xFF2A1A2A), Offset(c.x - w * 0.025f, c.y - h * 0.62f), Size(w * 0.05f, h * 0.6f))
                for (k in 0..5) drawLine(Color.White.copy(alpha = 0.7f), Offset(c.x - w * 0.018f + k * w * 0.007f, c.y - h * 0.6f), Offset(c.x - w * 0.018f + k * w * 0.007f, c.y + h * 0.12f), strokeWidth = 1f)
                drawRoundRect(Color(0xFF2A1A2A), Offset(c.x - w * 0.05f, c.y - h * 0.72f), Size(w * 0.1f, h * 0.12f), CornerRadius(w * 0.02f))
            }
            Paint.glow(this, Offset(w * 0.5f, h * 0.6f), w * 0.6f, Color(0xFFFF6FB5), 0.35f)
        }
        Art.Savanna -> {
            skyFor(Art.Happy, p, seed, h * 0.7f)
            Paint.sun(this, Offset(w * 0.55f, h * 0.6f), w * 0.11f, p.sun, Color(0xFFFF9A5C))
            drawRect(Color(0xFF2B1A1C), Offset(0f, h * 0.7f), Size(w, h * 0.3f))
            Paint.acacia(this, Offset(w * 0.42f, h * 0.72f), h * 0.45f, Color(0xFF1A0F14))
            Paint.acacia(this, Offset(w * 0.85f, h * 0.71f), h * 0.22f, Color(0xFF1A0F14))
        }
        Art.HipHop, Art.City, Art.Pop -> {
            skyFor(if (art == Art.Pop) Art.Chill else Art.LateNight, p, seed, h * 0.8f)
            if (art == Art.Pop) Paint.sun(this, Offset(w * 0.5f, h * 0.68f), w * 0.09f, p.sun, p.halo)
            Paint.city(this, h * 0.8f, h * 0.55f, Color(0xFF1A1229), Color(0xFFFFC27A), seed)
            drawRect(Color(0xFF120C1C), Offset(0f, h * 0.8f), Size(w, h * 0.2f))
            if (art == Art.HipHop) Paint.listener(this, Offset(w * 0.3f, h * 1.02f), h * 0.42f, Color(0xFF07050B), Color(0xFFFF7FC8))
        }
        Art.Classical -> {
            skyFor(art, p, seed, h * 0.72f)
            Paint.sun(this, Offset(w * 0.5f, h * 0.62f), w * 0.07f, p.sun, p.halo)
            Paint.water(this, h * 0.72f, h, p.near, p.mid, p.sun, w * 0.5f, seed)
            Paint.pagoda(this, Offset(w * 0.5f, h * 0.74f), h * 0.5f, 3, Color(0xFF3A2536), Color(0xFF1B1220), p.lamp)
        }
        Art.Indie -> {
            skyFor(art, p, seed, h * 0.7f)
            Paint.sun(this, Offset(w * 0.6f, h * 0.6f), w * 0.06f, p.sun, p.halo)
            for (i in 0..6) Paint.pine(this, Offset(w * (0.05f + i * 0.16f), h * (0.78f + (i % 2) * 0.05f)), h * (0.4f + (i % 3) * 0.12f), lerp(p.near, p.mid, (i % 3) * 0.2f))
            drawRect(p.ink, Offset(0f, h * 0.85f), Size(w, h * 0.15f))
        }
        Art.Discover -> {
            skyFor(Art.Chill, p, seed, h * 0.7f)
            Paint.sun(this, Offset(w * 0.5f, h * 0.55f), w * 0.06f, p.sun, p.halo)
            Paint.ridge(this, h * 0.62f, h * 0.2f, p.far, seed, peaks = 4)
            Paint.ridge(this, h * 0.75f, h * 0.15f, p.mid, seed + 1, peaks = 3)
            // a path leading toward the light
            drawPath(Path().apply { moveTo(w * 0.35f, h); cubicTo(w * 0.45f, h * 0.9f, w * 0.55f, h * 0.85f, w * 0.5f, h * 0.76f); lineTo(w * 0.52f, h * 0.76f); cubicTo(w * 0.6f, h * 0.85f, w * 0.6f, h * 0.9f, w * 0.65f, h); close() }, p.cloudLit.copy(alpha = 0.6f))
            Paint.blossomBush(this, Offset(w * 0.1f, h * 0.9f), w * 0.35f, h * 0.15f, p.petals, p.heart, seed)
        }
        Art.Landscape -> {
            skyFor(Art.Chill, p, seed, h * 0.7f)
            Paint.sun(this, Offset(w * (0.3f + (seed % 5) * 0.1f), h * 0.58f), w * 0.06f, p.sun, p.halo)
            Paint.ridge(this, h * 0.7f, h * 0.18f, p.far, seed, peaks = 4)
            Paint.hills(this, h * 0.82f, h * 0.05f, p.mid, seed + 1)
            Paint.treeline(this, h * 0.9f, h * 0.03f, p.near, seed + 2)
        }
    }
    // every card darkens toward its bottom edge, where its label sits
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), h * 0.55f, h), Offset(0f, h * 0.55f), Size(w, h * 0.45f))
}

private fun tractor(d: DrawScope, c: Offset, w: Float) = with(d) {
    val ink = Color(0xFF1A2A1A)
    drawRoundRect(Color(0xFF2F5A34), Offset(c.x - w * 0.35f, c.y - w * 0.28f), Size(w * 0.5f, w * 0.18f), CornerRadius(w * 0.03f))
    drawRect(Color(0xFF2F5A34), Offset(c.x - w * 0.05f, c.y - w * 0.5f), Size(w * 0.22f, w * 0.3f))
    drawRect(Color(0xFFBFD3FF).copy(alpha = 0.4f), Offset(c.x - w * 0.02f, c.y - w * 0.46f), Size(w * 0.16f, w * 0.12f))
    drawLine(ink, Offset(c.x - w * 0.28f, c.y - w * 0.28f), Offset(c.x - w * 0.28f, c.y - w * 0.42f), strokeWidth = w * 0.03f)
    drawCircle(ink, w * 0.16f, Offset(c.x + w * 0.08f, c.y - w * 0.04f))
    drawCircle(Color(0xFF6B6B5A), w * 0.06f, Offset(c.x + w * 0.08f, c.y - w * 0.04f))
    drawCircle(ink, w * 0.09f, Offset(c.x - w * 0.28f, c.y + w * 0.02f))
    drawCircle(Color(0xFF6B6B5A), w * 0.035f, Offset(c.x - w * 0.28f, c.y + w * 0.02f))
}

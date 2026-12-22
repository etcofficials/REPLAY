// MixArt.kt
// REPLAY (ETC LABS), shared by REPLAY for Android and REPLAY for Windows. REPLAY is built on Mochy Music by
// realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.etclabs.replay.design

import androidx.compose.ui.graphics.Color
import com.etclabs.replay.intel.MixTheme
import com.etclabs.replay.intel.Mood

/** each mix's painting, the same on both apps: its language, genre or mood */
fun artFor(theme: MixTheme): Art = when (theme) {
    MixTheme.Super -> Art.Chill
    MixTheme.Discovery -> Art.Discover
    is MixTheme.Language -> when (theme.language) { "punjabi", "haryanvi" -> Art.Fields; "hindi", "urdu" -> Art.Classical; "english" -> Art.City; else -> Art.Landscape }
    is MixTheme.GenreOf -> Art.forName(theme.genre.label)
    is MixTheme.MoodOf -> artFor(theme.mood)
}

fun artFor(mood: Mood): Art = when (mood) {
    Mood.Sad -> Art.Sad; Mood.Chill -> Art.Chill; Mood.Happy -> Art.Happy; Mood.Romantic -> Art.Romance; Mood.Energy -> Art.Energy; Mood.Workout -> Art.Energy
    Mood.Focus -> Art.Focus; Mood.LateNight -> Art.LateNight; Mood.Relaxing -> Art.Commute; Mood.Party -> Art.Party; Mood.Rainy -> Art.Rainy
}

/** Browse by Mood's chips, the same on both apps: the mood (null opens every mix), its icon and its colour */
data class MoodChipSpec(val label: String, val mood: Mood?, val glyph: Glyph, val color: Color)

val MoodChips = listOf(
    MoodChipSpec("Chill", Mood.Chill, Glyph.Leaf, Color(0xFF7FD3A4)),
    MoodChipSpec("Sad", Mood.Sad, Glyph.Heart, Color(0xFF8FA2D9)),
    MoodChipSpec("Happy", Mood.Happy, Glyph.Sun, Color(0xFFFFC56B)),
    MoodChipSpec("Energy", Mood.Energy, Glyph.Bolt, Color(0xFFFF6F7D)),
    MoodChipSpec("Workout", Mood.Workout, Glyph.Bolt, Color(0xFFFF9D5C)),
    MoodChipSpec("Late Night", Mood.LateNight, Glyph.Moon, Color(0xFFB79BFF)),
    MoodChipSpec("Focus", Mood.Focus, Glyph.Book, Color(0xFF7FC4B8)),
    MoodChipSpec("Rainy", Mood.Rainy, Glyph.Rain, Color(0xFF6FC3FF)),
    MoodChipSpec("Romantic", Mood.Romantic, Glyph.HeartFilled, Color(0xFFFF7FB4)),
    MoodChipSpec("Party", Mood.Party, Glyph.Sparkle, Color(0xFFE6A0FF)),
    MoodChipSpec("Mix", null, Glyph.Infinity, Color(0xFFFF8FC8)),
)

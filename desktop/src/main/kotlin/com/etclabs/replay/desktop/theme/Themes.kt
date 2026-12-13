// Themes.kt
// REPLAY for Windows (ETC Labs). The same theme names and colours as the Android app (docs/etc/THEMES.md).

package com.etclabs.replay.desktop.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeName(val label: String) {
    SYSTEM("System"),
    MIDNIGHT_DARK("Midnight Dark"),
    MIDNIGHT_LIGHT("Midnight Light"),
    EMERALD("Emerald"),
    AMOLED("AMOLED Black"),
    VINYL_DUSK("Vinyl Dusk"),
}

@Immutable
data class Tokens(
    val name: ThemeName,
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val ink: Color,
    val inkSoft: Color,
    val accent: Color,
    val accentAlt: Color,
    val onAccent: Color,
    val border: Color,
    val control: Color,
    val player: Color,
    val progressTrack: Color,
    val navigation: Color,
    val dialog: Color,
    val card: Color,
    val input: Color,
    val sheet: Color,
)

object Themes {
    val MidnightDark = Tokens(
        ThemeName.MIDNIGHT_DARK, false, Color(0xFF0C0B0F), Color(0xFF15131A), Color(0xFF1E1B24), Color(0xFFF5F2F7), Color(0xFFB6AFC0),
        Color(0xFFFFB38A), Color(0xFF8E7CFF), Color(0xFF1A1210), Color(0xFF2A2631), Color(0x14FFFFFF), Color(0xFF100E14),
        Color(0x2EFFFFFF), Color(0xFF0C0B0F), Color(0xFF1C1922), Color(0xFF17151C), Color(0xFF1A1820), Color(0xFF16141B),
    )
    val MidnightLight = Tokens(
        ThemeName.MIDNIGHT_LIGHT, true, Color(0xFFF7F5F9), Color(0xFFFFFFFF), Color(0xFFEFECF3), Color(0xFF17141C), Color(0xFF5E5868),
        Color(0xFFD9622B), Color(0xFF5B4BDB), Color(0xFFFFFFFF), Color(0xFFE2DEE8), Color(0x0F17141C), Color(0xFFFFFFFF),
        Color(0x2417141C), Color(0xFFF7F5F9), Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFFF1EEF4), Color(0xFFFFFFFF),
    )
    val Emerald = Tokens(
        ThemeName.EMERALD, false, Color(0xFF07110D), Color(0xFF0F1C17), Color(0xFF16271F), Color(0xFFEAF7F0), Color(0xFF9DB9AB),
        Color(0xFF5EE3A1), Color(0xFF2FB6A0), Color(0xFF04140C), Color(0xFF1F3329), Color(0x14EAF7F0), Color(0xFF0A1511),
        Color(0x2EEAF7F0), Color(0xFF07110D), Color(0xFF13221B), Color(0xFF0F1C17), Color(0xFF12201A), Color(0xFF0F1C17),
    )
    val Amoled = Tokens(
        ThemeName.AMOLED, false, Color(0xFF000000), Color(0xFF0A0A0A), Color(0xFF141414), Color(0xFFFFFFFF), Color(0xFFA8A8A8),
        Color(0xFFFFB38A), Color(0xFF8E7CFF), Color(0xFF1A1210), Color(0xFF1F1F1F), Color(0x14FFFFFF), Color(0xFF000000),
        Color(0x33FFFFFF), Color(0xFF000000), Color(0xFF101010), Color(0xFF0A0A0A), Color(0xFF0E0E0E), Color(0xFF080808),
    )
    val VinylDusk = Tokens(
        ThemeName.VINYL_DUSK, false, Color(0xFF140E12), Color(0xFF1E151B), Color(0xFF2A1D25), Color(0xFFF7EDE8), Color(0xFFC4AEB0),
        Color(0xFFE8A15A), Color(0xFFC2546E), Color(0xFF1C1008), Color(0xFF3A2932), Color(0x14F7EDE8), Color(0xFF180F15),
        Color(0x2EF7EDE8), Color(0xFF140E12), Color(0xFF23181F), Color(0xFF1E151B), Color(0xFF22171E), Color(0xFF1E151B),
    )

    fun of(name: ThemeName, systemDark: Boolean): Tokens = when (name) {
        ThemeName.SYSTEM -> if (systemDark) MidnightDark else MidnightLight
        ThemeName.MIDNIGHT_DARK -> MidnightDark
        ThemeName.MIDNIGHT_LIGHT -> MidnightLight
        ThemeName.EMERALD -> Emerald
        ThemeName.AMOLED -> Amoled
        ThemeName.VINYL_DUSK -> VinylDusk
    }
}

val LocalTokens = staticCompositionLocalOf { Themes.MidnightDark }

// Blend's identity colours, the same in every theme and on both platforms
val BlendCoral = Color(0xFFFF7A59)
val BlendTeal = Color(0xFF35D0BA)

fun Tokens.colorScheme(): ColorScheme =
    if (isLight) lightColorScheme(
        primary = accent, onPrimary = onAccent, secondary = accentAlt, background = background, onBackground = ink,
        surface = surface, onSurface = ink, surfaceVariant = elevated, onSurfaceVariant = inkSoft, outline = border,
        surfaceContainer = card, surfaceContainerHigh = dialog, surfaceContainerHighest = elevated,
    ) else darkColorScheme(
        primary = accent, onPrimary = onAccent, secondary = accentAlt, background = background, onBackground = ink,
        surface = surface, onSurface = ink, surfaceVariant = elevated, onSurfaceVariant = inkSoft, outline = border,
        surfaceContainer = card, surfaceContainerHigh = dialog, surfaceContainerHighest = elevated,
    )

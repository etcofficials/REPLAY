// ReplayThemes.kt
// ETC Labs addition. REPLAY is built on Mochy Music by realidkroo (github.com/realidkroo/mochy-music), GPL-3.0.

package com.mochyy.mochymusic.etc.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.rememberPreference

/** the theme the listener picked; System follows Android's light or dark setting */
val EtcThemeKey = stringPreferencesKey("etc_theme")

const val ThemeRoute = "etc_theme"

/**
 * REPLAY's themes. The same names and colours are used by REPLAY for Windows (docs/etc/THEMES.md), so the two feel
 * like one product. Each theme is a full set of tokens, not just a background colour.
 */
enum class ReplayThemeName(val label: Int) {
    SYSTEM(R.string.etc_theme_system),
    MIDNIGHT_DARK(R.string.etc_theme_midnight_dark),
    MIDNIGHT_LIGHT(R.string.etc_theme_midnight_light),
    EMERALD(R.string.etc_theme_emerald),
    AMOLED(R.string.etc_theme_amoled),
    VINYL_DUSK(R.string.etc_theme_vinyl_dusk),
}

@Immutable
data class ReplayTokens(
    val name: ReplayThemeName,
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

object ReplayThemes {
    val MidnightDark = ReplayTokens(
        ReplayThemeName.MIDNIGHT_DARK, false,
        background = Color(0xFF0C0B0F), surface = Color(0xFF15131A), elevated = Color(0xFF1E1B24),
        ink = Color(0xFFF5F2F7), inkSoft = Color(0xFFB6AFC0), accent = Color(0xFFFFB38A), accentAlt = Color(0xFF8E7CFF),
        onAccent = Color(0xFF1A1210), border = Color(0xFF2A2631), control = Color(0x14FFFFFF), player = Color(0xFF100E14),
        progressTrack = Color(0x2EFFFFFF), navigation = Color(0xFF0C0B0F), dialog = Color(0xFF1C1922), card = Color(0xFF17151C),
        input = Color(0xFF1A1820), sheet = Color(0xFF16141B),
    )
    val MidnightLight = ReplayTokens(
        ReplayThemeName.MIDNIGHT_LIGHT, true,
        background = Color(0xFFF7F5F9), surface = Color(0xFFFFFFFF), elevated = Color(0xFFEFECF3),
        ink = Color(0xFF17141C), inkSoft = Color(0xFF5E5868), accent = Color(0xFFD9622B), accentAlt = Color(0xFF5B4BDB),
        onAccent = Color(0xFFFFFFFF), border = Color(0xFFE2DEE8), control = Color(0x0F17141C), player = Color(0xFFFFFFFF),
        progressTrack = Color(0x2417141C), navigation = Color(0xFFF7F5F9), dialog = Color(0xFFFFFFFF), card = Color(0xFFFFFFFF),
        input = Color(0xFFF1EEF4), sheet = Color(0xFFFFFFFF),
    )
    val Emerald = ReplayTokens(
        ReplayThemeName.EMERALD, false,
        background = Color(0xFF07110D), surface = Color(0xFF0F1C17), elevated = Color(0xFF16271F),
        ink = Color(0xFFEAF7F0), inkSoft = Color(0xFF9DB9AB), accent = Color(0xFF5EE3A1), accentAlt = Color(0xFF2FB6A0),
        onAccent = Color(0xFF04140C), border = Color(0xFF1F3329), control = Color(0x14EAF7F0), player = Color(0xFF0A1511),
        progressTrack = Color(0x2EEAF7F0), navigation = Color(0xFF07110D), dialog = Color(0xFF13221B), card = Color(0xFF0F1C17),
        input = Color(0xFF12201A), sheet = Color(0xFF0F1C17),
    )
    val Amoled = ReplayTokens(
        ReplayThemeName.AMOLED, false,
        background = Color(0xFF000000), surface = Color(0xFF0A0A0A), elevated = Color(0xFF141414),
        ink = Color(0xFFFFFFFF), inkSoft = Color(0xFFA8A8A8), accent = Color(0xFFFFB38A), accentAlt = Color(0xFF8E7CFF),
        onAccent = Color(0xFF1A1210), border = Color(0xFF1F1F1F), control = Color(0x14FFFFFF), player = Color(0xFF000000),
        progressTrack = Color(0x33FFFFFF), navigation = Color(0xFF000000), dialog = Color(0xFF101010), card = Color(0xFF0A0A0A),
        input = Color(0xFF0E0E0E), sheet = Color(0xFF080808),
    )
    // a warm record-shop dusk: amber and rose on deep plum, for listening late
    val VinylDusk = ReplayTokens(
        ReplayThemeName.VINYL_DUSK, false,
        background = Color(0xFF140E12), surface = Color(0xFF1E151B), elevated = Color(0xFF2A1D25),
        ink = Color(0xFFF7EDE8), inkSoft = Color(0xFFC4AEB0), accent = Color(0xFFE8A15A), accentAlt = Color(0xFFC2546E),
        onAccent = Color(0xFF1C1008), border = Color(0xFF3A2932), control = Color(0x14F7EDE8), player = Color(0xFF180F15),
        progressTrack = Color(0x2EF7EDE8), navigation = Color(0xFF140E12), dialog = Color(0xFF23181F), card = Color(0xFF1E151B),
        input = Color(0xFF22171E), sheet = Color(0xFF1E151B),
    )

    fun of(name: ReplayThemeName, systemDark: Boolean): ReplayTokens = when (name) {
        ReplayThemeName.SYSTEM -> if (systemDark) MidnightDark else MidnightLight
        ReplayThemeName.MIDNIGHT_DARK -> MidnightDark
        ReplayThemeName.MIDNIGHT_LIGHT -> MidnightLight
        ReplayThemeName.EMERALD -> Emerald
        ReplayThemeName.AMOLED -> Amoled
        ReplayThemeName.VINYL_DUSK -> VinylDusk
    }

    fun parse(raw: String?): ReplayThemeName = ReplayThemeName.entries.firstOrNull { it.name == raw } ?: ReplayThemeName.MIDNIGHT_DARK
}

val LocalReplayTheme = staticCompositionLocalOf { ReplayThemes.MidnightDark }

/** the picked theme, resolved against Android's light/dark setting for System */
@Composable
fun rememberReplayTokens(): ReplayTokens {
    val (raw) = rememberPreference(EtcThemeKey, ReplayThemeName.MIDNIGHT_DARK.name)
    return ReplayThemes.of(ReplayThemes.parse(raw), isSystemInDarkTheme())
}

/** Material's colour scheme from a REPLAY theme, so dialogs, fields, sheets and menus follow it too */
fun ReplayTokens.colorScheme(): ColorScheme =
    if (isLight) lightColorScheme(
        primary = accent, onPrimary = onAccent, primaryContainer = elevated, onPrimaryContainer = ink,
        secondary = accentAlt, onSecondary = Color.White, secondaryContainer = elevated, onSecondaryContainer = ink,
        background = background, onBackground = ink, surface = surface, onSurface = ink,
        surfaceVariant = elevated, onSurfaceVariant = inkSoft, surfaceTint = surface, outline = border, outlineVariant = border,
        surfaceContainer = card, surfaceContainerHigh = dialog, surfaceContainerHighest = elevated, surfaceContainerLow = surface,
        surfaceContainerLowest = background,
    ) else darkColorScheme(
        primary = accent, onPrimary = onAccent, primaryContainer = elevated, onPrimaryContainer = ink,
        secondary = accentAlt, onSecondary = Color.White, secondaryContainer = elevated, onSecondaryContainer = ink,
        background = background, onBackground = ink, surface = surface, onSurface = ink,
        surfaceVariant = elevated, onSurfaceVariant = inkSoft, surfaceTint = surface, outline = border, outlineVariant = border,
        surfaceContainer = card, surfaceContainerHigh = dialog, surfaceContainerHighest = elevated, surfaceContainerLow = surface,
        surfaceContainerLowest = background,
    )

/** the theme picker: every theme shown as itself, with System first */
@Composable
fun ThemeScreen(navController: NavController) {
    val (raw, setRaw) = rememberPreference(EtcThemeKey, ReplayThemeName.MIDNIGHT_DARK.name)
    val picked = ReplayThemes.parse(raw)
    val t = LocalReplayTheme.current
    val page by animateColorAsState(t.background, tween(350), label = "themePage")
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(page),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top + 12.dp, bottom = 160.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.etc_theme_title), color = t.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.etc_theme_note), color = t.inkSoft, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
        }
        items(ReplayThemeName.entries.toList(), key = { it.name }) { name ->
            val sample = ReplayThemes.of(name, systemDark = name != ReplayThemeName.SYSTEM || !t.isLight)
            ThemeCard(name, sample, selected = name == picked) { setRaw(name.name) }
        }
    }
}

@Composable
private fun ThemeCard(name: ReplayThemeName, sample: ReplayTokens, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(sample.background)
            .border(if (selected) 2.dp else 1.dp, if (selected) sample.accent else sample.border, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        // a tiny player in the theme's own colours
        Column(Modifier.width(92.dp).clip(RoundedCornerShape(14.dp)).background(sample.card).padding(10.dp)) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(sample.accentAlt))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(sample.progressTrack)) {
                Box(Modifier.fillMaxWidth(0.6f).height(4.dp).background(sample.accent))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(name.label), color = sample.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (name == ReplayThemeName.SYSTEM) Text(stringResource(R.string.etc_theme_system_note), color = sample.inkSoft, fontSize = 13.sp)
        }
        if (selected) Box(Modifier.size(22.dp).clip(CircleShape).background(sample.accent))
    }
}

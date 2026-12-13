# REPLAY themes

Android (`etc/theme/ReplayThemes.kt`) and Windows (REPLAY Desktop, `theme/Themes.kt`) use these exact names and
colours. The selection is saved per device. "System" follows the OS light or dark setting and picks Midnight Light
or Midnight Dark.

| Token | Midnight Dark | Midnight Light | Emerald | AMOLED Black | Vinyl Dusk |
|---|---|---|---|---|---|
| background | `#0C0B0F` | `#F7F5F9` | `#07110D` | `#000000` | `#140E12` |
| surface | `#15131A` | `#FFFFFF` | `#0F1C17` | `#0A0A0A` | `#1E151B` |
| elevated | `#1E1B24` | `#EFECF3` | `#16271F` | `#141414` | `#2A1D25` |
| ink (primary text) | `#F5F2F7` | `#17141C` | `#EAF7F0` | `#FFFFFF` | `#F7EDE8` |
| inkSoft (secondary text) | `#B6AFC0` | `#5E5868` | `#9DB9AB` | `#A8A8A8` | `#C4AEB0` |
| accent | `#FFB38A` | `#D9622B` | `#5EE3A1` | `#FFB38A` | `#E8A15A` |
| accentAlt | `#8E7CFF` | `#5B4BDB` | `#2FB6A0` | `#8E7CFF` | `#C2546E` |
| onAccent | `#1A1210` | `#FFFFFF` | `#04140C` | `#1A1210` | `#1C1008` |
| border | `#2A2631` | `#E2DEE8` | `#1F3329` | `#1F1F1F` | `#3A2932` |
| control | white 8% | ink 6% | ink 8% | white 8% | ink 8% |
| player | `#100E14` | `#FFFFFF` | `#0A1511` | `#000000` | `#180F15` |
| progressTrack | white 18% | ink 14% | ink 18% | white 20% | ink 18% |
| navigation | = background | = background | = background | = background | = background |
| dialog | `#1C1922` | `#FFFFFF` | `#13221B` | `#101010` | `#23181F` |
| card | `#17151C` | `#FFFFFF` | `#0F1C17` | `#0A0A0A` | `#1E151B` |
| input | `#1A1820` | `#F1EEF4` | `#12201A` | `#0E0E0E` | `#22171E` |
| sheet | `#16141B` | `#FFFFFF` | `#0F1C17` | `#080808` | `#1E151B` |

**Artwork accents.** The current song's dominant colour is blended about 30–35% into the theme's accent. It's used
for the accents, progress, the mini player and small ambient details only, never to recolour the whole app. It
changes over about 400 ms, and the palette is cached per artwork.

**Blend's identity colours.** Coral `#FF7A59` and teal `#35D0BA`, the two discs of the Blend mark. They stay the
same in every theme.

**Known limitation (Android).** Mochy's own screens were built dark-only (`ForceDarkTheme` in `ui/theme/Theme.kt`)
and hardcode white text in many places. REPLAY's screens, and Material components everywhere (dialogs, fields,
sheets, menus), follow every theme. In Midnight Light, Mochy's original screens stay dark.

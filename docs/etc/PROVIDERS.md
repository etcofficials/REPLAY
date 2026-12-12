# Music providers in ETC Music (all preserved from Mochy)

ETC Music changes no provider. Everything below is Mochy's, in the same place, working the same way. ETC Labs added
no streaming service and removed none.

## How Mochy gets music: "bring your own source"

Mochy's core app has **no built-in online catalog**. `backend/CatalogBackend.kt` is a router that sends search,
browse, home, radio, lyrics and stream requests to whichever installed **source pack** (`.mochypck`) is active. With
none installed, the app runs as an offline/local player. Packs are signed binaries described in
`docs/notes/mochypck.md`, run in an isolated sandbox process (`modules/pack/sandbox/`), and talk to the app over AIDL
through the module API in `modules/api` (`com.mochyy.mochymusic.module.*`). That API's class names are why ETC Music
keeps Mochy's Kotlin namespace: packs are compiled against it.

## Inventory

| Provider | What it does | Where | Ships in the APK? |
|---|---|---|---|
| **Mochy Essentials pack 1.0.3** (by ryukeicii) | The main online source, preinstalled on first start | `app/src/main/assets/packs/mochy-essentials.mochypck`, installed by `modules/pack/PreinstalledPacks.kt` | Yes (binary) |
| ↳ `mochy.innertube` YouTube Music (InnerTube) | Search, suggestions, home feed, explore, charts, moods, artist/album/playlist pages, radio and Up Next, related, captions, account sync, audio and video streams; InnerTubeX engine with a health-ranked legacy multi-client fallback (cipher, PoToken) | inside the pack (`EssentialsCatalogModule`); stream solver scripts in `app/src/main/assets/solver/` | Yes |
| ↳ `mochy.lyrics_bundle` | 14 lyrics sources: BetterLyrics (Apple Music), Unison, YouLyPlus, lrc.red, SimpMusic, LRCLIB, Deezer, NetEase, QQ Music, KuGou, YouTube lyrics/captions and more | inside the pack (`EssentialsLyricsModule`), plugged in through `lyrics/PackLyricsProvider.kt` | Yes |
| ↳ `mochy.covers` | 1200px album covers and artist images from Apple Music, Deezer, YouTube Music | inside the pack | Yes |
| ↳ `mochy.canvas` | Apple, Tidal and Spotify animated canvases and backgrounds | inside the pack | Yes |
| ↳ song info | Musixmatch, Genius, Wikipedia song info | inside the pack | Yes |
| **Monochrome** | Lossless FLAC streams from Monochrome's track streamer (server run by Monochrome; can be down on their side) | `modules/monochrome` (`MonochromeModule`), registered in `modules/ModuleRegistry.kt` | Yes (built in, off until enabled) |
| **JioSaavn** | JioSaavn catalog in AAC up to 320 kbps | `modules/jiosaavn` (`JioSaavnModule`), `ModuleRegistry.kt` | Yes (built in) |
| **Apple Music** | Library import and links | `modules/applemusic` + `modules/applemusic-pack` | No, separate pack |
| **Spotify** | Sign-in, playlists, saved albums, link copy and resolution, canvas token | `modules/spotify` + `modules/spotify-pack` | No, separate pack |
| **Navidrome** | Your own Navidrome/Subsonic server | `modules/navidrome` + `modules/navidrome-pack` | No, separate pack |
| **Web modules / JS modules / code modules** | Community song sources, lyrics, looks; added from a link or a file | `modules/web`, `modules/` | User-added |
| **Last.fm, Libre.fm, ListenBrainz** | Scrobbling, now playing, love sync | `providers/lastfm`, `scrobble/` | Yes (needs keys/sign-in) |
| **ShazamKit** | Song recognition | `providers/shazamkit`, `recognition/` | Yes |
| **Kurl and other link resolvers** | "Share to streaming apps" and finding a song across services | `linkresolver/`, `docs/notes/link-resolvers.md` | Yes |
| **AutoEQ** | Headphone equalizer database | `eq/autoeq/` | Yes |
| **Translation** | Lyrics translation through DeepL, OpenRouter, Mistral, Google | `api/`, `lyrics/LyricsTranslationHelper.kt` | Yes (DeepL/OpenRouter/Mistral need the user's own key) |
| **Playback engine** | Media3/ExoPlayer with HLS/DASH, FFmpeg decoders (ALAC, FLAC, Opus…), native FLAC, AAudio/USB DAC output, reverb and FX | `playback/`, `app/src/main/cpp/` | Yes |

`gradle/libs.versions.toml` also lists `NewPipeExtractor` and `innertubex`, but no module depends on them: the
InnerTube code is compiled into the essentials pack.

## What needs configuration or credentials

| Provider | Requirement |
|---|---|
| YouTube Music account sync | the user signs in to YouTube Music in the app (optional; search and play work without it) |
| Spotify / Apple Music import | the user's own account, on the service's own page, after installing the pack |
| Last.fm | `LASTFM_API_KEY` / `LASTFM_SECRET` at build time, then user sign-in. Libre.fm works without keys |
| ListenBrainz | the user's token |
| Dropbox / OneDrive backup | `DROPBOX_APP_KEY` / `ONEDRIVE_CLIENT_ID` registered by ETC Labs with the `etc-music-backup://` redirects |
| Discord status | `DISCORD_CLIENT_ID` of ETC Music's Discord application ([DISCORD.md](DISCORD.md)) |
| Mochy Module Store / Mochy's Bar module feed | **not available**: they only answer official Mochy builds, which carry a key that isn't in the public code (`cpp/store_guard.cpp`, `modules/browser/ModuleFeed.kt`). Upstream's own design, unchanged |

## Pack trust in ETC Music

Pack signatures are checked against the public key of Mochy's maintainer that's built into the app, so the bundled
essentials pack and official Mochy packs are accepted as "official" exactly as in Mochy. ETC Labs can't sign packs
with that key. A pack ETC Labs builds itself installs as a community pack: it runs in the same locked sandbox, the app
shows a trust warning first, and it can't bring native code.

## Licensing note on the essentials pack

The essentials pack ships as a prebuilt binary; its source isn't in this repository. Mochy itself ships it the same
way. Before ETC Labs distributes binaries publicly, it should confirm the pack's licence and get its corresponding
source from upstream (realidkroo / ryukeicii), or leave the pack out of distributed builds and let users add it
themselves. See [STATUS.md](STATUS.md).

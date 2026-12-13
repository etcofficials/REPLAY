# REPLAY + Blend + Windows + ETC LAB: completion report

14 Dec 2026. Every claim below links to a log, test or command in this repository. Nothing was tested on a phone.

## Summary

| Deliverable | State |
|---|---|
| REPLAY Blend backend (Supabase) | **Done and live.** 51/51 live checks |
| REPLAY Blend on Android | **Done and compiled** (`replay8-compile-1.log`, no errors) |
| Android themes (5 and System) | **Done and compiled.** Limitation: Mochy's dark-only screens stay dark in Midnight Light |
| New Android APK with Blend and themes | **Not built yet.** Packaging was stopped for low memory (see Blockers) |
| Android GitHub release | **Not published.** Waits for the APK |
| REPLAY source on GitHub | **Published:** https://github.com/etcofficials/REPLAY (public, GPL-3.0, full history) |
| REPLAY for Windows (native, Compose for Desktop) | **Written, not compiled yet.** It needs Gradle, which waits on memory |
| Windows installer and portable build | **Not built yet.** Inno Setup script ready (`desktop/packaging/replay.iss`) |
| Windows GitHub release | **Not published.** Waits for the build |
| ETC LAB website | **Written.** Built locally against the live GitHub API; all 7 download links return 200 |
| ETC LAB repository | **Published:** https://github.com/etcofficials/etc-lab |
| Website deployment | **Live and verified:** https://etcofficials.github.io/etc-lab/. Home, Software, project pages, Downloads, Updates, About, Contact and the stylesheet return 200; an unknown path returns the 404 page. The first deploy failed on GitHub's side ("Deployment failed, try again later") and succeeded on rerun |

## Blend

- **Design:** `docs/etc/BLEND.md`.
- **Backend:** `supabase/migrations/20261216000000_etc_blend.sql`, plus `…000100` and `…000200` (generate fixes).
- **What it does:**
  - create a Blend; invite by code (7 days, 10 uses) or by username, which the invitee accepts or declines;
  - preview before joining; leave, or the owner removes someone;
  - rename; activity log; participants with join dates.
- **Playlist:** compatibility-based, never turn-taking (shared favourites, then compatible discoveries via common
  artists, then a few capped picks). Skipped songs are excluded. At most 50 songs, spread across members.
- **Refresh:** only when someone's taste or the membership changed. A manual refresh is allowed once a minute.
  Android also refreshes during the background cloud sync.
- **Compatibility:** weighted overlap of top artists (70%) and top songs (30%), shown 0–100, with the common artists.
  Labelled in the app as a rough guide, not a measurement.
- **Privacy:**
  - each member uploads only a taste summary;
  - nobody, other members included, can read another member's summary;
  - the playlist is computed server-side;
  - RLS on every table, and membership is checked inside every function.
- **Live tests:** `tools/etc/test_blend_live.py` against the real project. **51/51 passed**
  (`build-output/replay8-blend-live-3.log`). It covers outsiders, non-owners, taste privacy, decline and accept, the
  playlist reasons, skips, the refresh rules, leave, remove, rename and activity. Two backend bugs were found by these
  tests and fixed.
- **Android:** `app/src/main/kotlin/.../etc/blend/` (repository, taste builder, screens):
  - Blend's own visual identity (two discs, coral and teal);
  - entries on Home, the Profile page and Settings;
  - the `replay://blend/<CODE>` link.
- **Windows:** `desktop/.../data/Blend.kt` and `ui/BlendPages.kt`. Same backend, same taste format and weights.

## Android themes

- `etc/theme/ReplayThemes.kt`: Midnight Dark, Midnight Light, Emerald, AMOLED Black, Vinyl Dusk, and System (follows
  Android). Each is a full set of tokens (`docs/etc/THEMES.md`).
- Material's colour scheme (dialogs, fields, sheets, menus) and REPLAY's own screens (Home, Profile, Library, Blend,
  theme picker) follow the theme. The choice is saved.
- Artwork accents stay subtle (30–35% blend, 400 ms).
- **Limitation:** Mochy's original screens hardcode a dark look (`ForceDarkTheme`), so they stay dark in Midnight
  Light. Rewriting hundreds of Mochy screens wasn't attempted.

## Account, cloud and Discord (from earlier in this phase, still valid)

- ETC Account and REPLAY Cloud: **72/72 live checks** (`build-output/replay7-supabase-live-3.log`).
- Discord: Application ID configured.
  - A PC check suggests Public Client is on.
  - The redirect URI and Social SDK settings need confirming in the portal.
  - Rich Presence has not been verified with a real Discord client.
- Windows Discord uses Discord's documented local RPC pipe with the Application ID: no token or secret.

## REPLAY for Windows: what's written (`desktop/`)

- **Stack:** Compose for Desktop 1.11.1 and Kotlin 2.3.10 on JDK 21. Native, not a WebView or an emulator.
- **Layout:**
  - collapsible sidebar (Home, Search, Your Library, Liked Songs, Playlists, Albums, Artists, Recently Played,
    Downloads, Blend, Listen Together, Profile, Settings);
  - workspace grids;
  - right panel (queue or synced lyrics, collapsible);
  - persistent bottom player (artwork, title, artist, like, shuffle, previous, play/pause, next, repeat, progress,
    queue, lyrics, volume).
- **Features:**
  - ETC Account: sign in, register with recovery codes, recover, sign out; session kept in `%APPDATA%\REPLAY`;
  - REPLAY Cloud library: likes, playlists, albums, artists, history; offline cache and an offline write queue;
    plays are written back to the cloud;
  - Daylist from real history (only shown with enough history);
  - Blend, the full flow;
  - search, plus playback through yt-dlp and FFmpeg; autoplay from the song's radio;
  - synced lyrics (LRCLIB); Discord RPC; the same five themes plus System;
  - keyboard shortcuts, tooltips, context menus, a resizable window with a minimum size, high-DPI.
- **Honest gaps:**
  - Downloads and Listen Together are labelled "not in REPLAY for Windows yet";
  - there's no drag-to-reorder in the queue (it uses a context menu);
  - saved albums and artists open no detail page.
- **Helpers:**
  - yt-dlp 2026.12.12, checksum verified against its release;
  - FFmpeg, copied from `G:\DevTools\ffmpeg`;
  - both are in `desktop/appResources/windows/bin` (git-ignored).

## Website (ETC LAB)

- Repository https://github.com/etcofficials/etc-lab, source in `G:\ETC-LAB`.
- **How it's built:** curated text in `catalog/projects.json`; `scripts/build.mjs` builds the pages from live GitHub
  releases; a Pages workflow rebuilds on push, daily and on demand.
- **Pages:** Home, Software (search; platform, category and status filters; sort), seven project pages, Downloads
  (your platform highlighted), Updates, About, Contact, 404, sitemap and robots.
- **Themes:** dark and light, saved. Reduced motion is respected.
- **Catalogue (honest statuses):**
  - REPLAY (Beta, no release yet);
  - GPUFusion v1.14.1, MicFix v1.0.0, DayOS v2.0.0 (Released);
  - LumaForge v0.4.0 (Beta);
  - LumaCapture (In Development: its release has no files);
  - ETC Labs Gen 1 (Experimental: no releases, links to its site).
- **Local build verified:** 7 projects and 17 releases. Every download link was HEAD-checked: 7/7 returned 200.

## Blockers (exact)

1. **Low memory.** Claude Code stopped the Android FAST packaging (`replay-fast-build-10.log`, at
   `dexBuilderArm64FossFast`), and its rules don't allow restarting a stopped build without you. The Kotlin compile
   with Blend and themes had already succeeded. The rerun only needs packaging:
   `.\gradlew.bat :app:assembleArm64FossFast --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process`
2. **Windows app build.** It needs the same Gradle and memory:
   `.\gradlew.bat -p desktop createDistributable`, then zip
   `desktop\build\compose\binaries\main\app\REPLAY` as the portable build, then run
   `G:\DevTools\InnoSetup6\ISCC.exe desktop\packaging\replay.iss` for the installer.
3. **Windows playback test.** The permission system denied running the downloaded yt-dlp on this PC, so Windows
   search and playback are untested.
4. **Releases.** The Android and Windows GitHub releases wait for 1 and 2. The release notes are ready in
   `build-output/release-notes-android.md`.

To lift blocker 1 for background builds, start Claude Code with `CLAUDE_CODE_DISABLE_BG_SHELL_PRESSURE_REAP=1`, or
run the commands above yourself with other apps closed.

## Not claimed

- No phone testing.
- No Windows runtime testing.
- No Discord Rich Presence verification.
- No performance measurements (none were invented).

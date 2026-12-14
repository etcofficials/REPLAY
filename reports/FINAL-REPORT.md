# REPLAY + Blend + Windows + ETC LAB: completion report

14 Dec 2026, updated after the builds and releases. Every claim below links to a log, test or command in this
repository. Nothing was tested on a phone.

## Summary

| Deliverable | State |
|---|---|
| REPLAY Blend backend (Supabase) | **Done and live.** 51/51 live checks |
| REPLAY Blend on Android | **Done and compiled** (`replay8-compile-1.log`, no errors) |
| Android themes (5 and System) | **Done and compiled.** Limitation: Mochy's dark-only screens stay dark in Midnight Light |
| New Android APK with Blend and themes | **Built and checked** (`replay-fast-build-11.log`, [BUILD-REPORT.md](BUILD-REPORT.md)). SHA-256 `a6ca822f…0997` |
| Android GitHub release | **Published (pre-release):** https://github.com/etcofficials/REPLAY/releases/tag/android-v1.0.0-beta. The downloaded APK matches its SHA-256 |
| REPLAY source on GitHub | **Published:** https://github.com/etcofficials/REPLAY (public, GPL-3.0, full history) |
| REPLAY for Windows (native, Compose for Desktop) | **Built** (`replay-desktop-build-4.log`) **and partly tested on this PC** (see below) |
| Windows installer and portable build | **Built:** `REPLAY-1.0.0-windows-x64-setup.exe` (Inno Setup) and `REPLAY-1.0.0-windows-x64-portable.zip`, in `build-output/windows` |
| Windows GitHub release | **Published (pre-release):** https://github.com/etcofficials/REPLAY/releases/tag/windows-v1.0.0-beta. Both downloads match their SHA-256 |
| ETC LAB website | **Done.** Each project offers its newest download per platform, so REPLAY shows the APK, the installer and the portable ZIP. On the live site, all 10 download buttons return 200 |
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

## REPLAY for Windows: tested on this PC

The built app was run on this PC (Windows 10 Pro) and checked from screenshots:

- It starts. Home, Settings and Blend render correctly, with the sidebar, the bottom player and the panels.
- Theme switching works (Midnight Dark, Midnight Light, Emerald), and the choice is kept after a restart.
- Against the live backend, with two throwaway accounts:
  - creating an account; the session kept after a restart; signing out;
  - creating a Blend and making an invite code;
  - the second account looking up the code (the preview showed the name and the creator) and joining;
  - both members listed with their join dates.
- **Two bugs found and fixed:**
  - Windows drew several player symbols as colour emoji; they're now vector icons;
  - the recovery codes were never shown after registering (the forms holding them disappeared when the new session
    signed in). The codes now live on the Settings page, and the retest showed them.
- **Cleanup:** the test accounts and the test Blend were deleted from the live project, and the app's local test data
  (`%APPDATA%\REPLAY`) was removed.
- **Not tested:**
  - search and playback (running yt-dlp was denied on this PC), synced lyrics, Discord status;
  - running the installer (it wasn't installed on this PC). The portable ZIP is the exact app folder tested.

## Remaining

1. **Phone testing.** Only after ETC Labs authorises a test phone; never the primary Galaxy A36.
2. **Lint** hasn't been re-run on the Blend and theme code (it needs a lot of memory).
3. **Windows search and playback** stay untested until running yt-dlp is allowed on this PC.
4. **Discord portal:** add the redirect `discord-1581739037344014497:/authorize/callback`, and confirm Public Client
   and the Social SDK. **Supabase:** turn off "Allow new users to sign up" for email.

## Not claimed

- No phone testing.
- No Windows playback testing, and no installer run.
- No Discord Rich Presence verification.
- No performance measurements (none were invented).

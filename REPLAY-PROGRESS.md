# REPLAY progress (resume point)

Last updated: 22 Dec 2026.

## REPLAY 2.0 (22 Dec 2026)

- One version for both platforms: Android 2.0 (code 100) and Windows 2.0 (package 2.0.0, code 20000). Same package id and
  signing certificate as every earlier APK, so it installs over them.
- How it is released, and why there are three GitHub releases per version: [releases/README.md](releases/README.md).
- Recommendations live in `shared/intel` and the design in `shared/design`; both apps compile them.
- Android build: 19 Dec 2026 02:46, tested on the OPPO CPH2179 that day. Windows build: 22 Dec 2026, self-tested on the
  development PC (`REPLAY_AUTOPILOT`).
- Left for 2.0.1: a song played from *Suggested for You* should be followed by its own radio, not by the same row.
- Still open: a dedicated signing key, a code-signed Windows installer.

## Earlier state

## Current state (16 Dec 2026)

### Published
- **Android 1.6.0 (88)**, GitHub `android-v1.6.0` (latest), ETC LAB page and in-app update metadata, verified live
  (download SHA-256 `2341c4a7…d9d6` matches). Signed with the persistent debug key (same cert as every REPLAY APK,
  `5f191730…078f`); published on the owner's explicit instruction. No production keystore exists yet.
- Android 1.5.1 (87) and 1.5.0 (86) before it, same key.
- **Windows 1.1.0**: `windows-v1.1.0` being published (not marked latest, so Android stays "latest" for the site and the
  `releases/latest/download` links). Metadata asset `replay-windows-update.json` (platform "windows").

### Android 1.5.1 / 1.6.0 changes
- Glass redraw loop fixed (GlassKit: read-free generation bump; GL fallback bars follow plain `backdropGen`):
  Library idle render thread 67–79% → 0 on OPPO CPH2179. Home 30–70% (its own animated lights).
- Listen with me: allow switch starts a session at once; title no longer links to YouTube Music; default buttons
  "Get REPLAY" (download page) + labelled YouTube Music.
- New Releases keeps last good list, one retry after 30 s. Upstream ports 3de10db5, bbbd733a.
- 1.6.0: update pop-up (24 h reminder, once per session, critical flag), Now Playing recommendations row
  (ReplayMixes.related), Recap story rebuild with picture sharing, Trending row, reveal wipes/light sweeps, Library
  entrance, looping visuals in own layers.
- Tested on OPPO: earlier 1.6.0 candidate (endings screen on/off, idle). The final 1.6.0 build was published without a
  device pass on the owner's instruction. Unit tests: 66/66 pass.

### Windows 1.1.0 changes (desktop/)
- Welcome screen, Updates.kt + UpdateDialog.kt (pop-up, resumable checked download, silent install + relaunch),
  Listen.kt + ListenPage.kt (Listen Together, same RPCs/realtime as Android), Recommend.kt (Home rows), Recap.kt +
  RecapPage.kt. Desktop tests 7/7. Smoke test on this PC: idle 0% CPU, ~384 MB.
- Build: `.\gradlew.bat -p desktop test createDistributable`, then `ISCC.exe /DAppVersion=x.y.z desktop\packaging
eplay.iss`
  (`G:\DevTools\InnoSetup6\ISCC.exe`). Scripts in build-output/run-desktop-*.ps1.

### Still open
- Production signing key (Android) and code-signing (Windows).
- Not device-verified: update pop-up (needs a newer release), Recap story (test account not eligible), recommendations
  row actions, Discord/Listen with two devices, Windows update install path, Windows Listen Together.
- Home idle load 30–70% render thread (animated lights × glass re-blur on Android 10 GL fallback).
- Upstream audit report document; wake-lock/polling audit; battery/heat measurement (phone always on USB power).
- Google sign-in: not supported by the ETC Account backend (username/password only).

## Rules that always apply

- Never touch the primary Galaxy A36. Install nothing on any phone until the older test phone is connected **and**
  explicitly authorised. Don't uninstall Mochy or touch its data, clear app data, or reset the phone.
- No fake credentials, no fabricated test results, no service-role keys in the APK, no raw recovery code anywhere.
- ETC Account is username and password only (no Google). Discord through official OAuth only.
- The final FAST APK is built last, after all implementation and testing. Back up the previous APK first; never
  overwrite backups.
- Build env: `JAVA_HOME=G:/DevTools/jdk-21`, `GRADLE_USER_HOME=G:/Gradle/.gradle`, add
  `-Pkotlin.compiler.execution.strategy=in-process`. The PC runs low on memory: run one Gradle job at a time.
- Commits end with the Co-Authored-By / Claude-Session lines (see git log).

## Checklist

### Done (implemented and compiled)
- [x] REPLAY branding (visible text); internal Mochy names kept on purpose
- [x] Mochy donation, rating and support prompts removed
- [x] Onboarding: Welcome → Terms & Privacy (versioned, re-acceptance) → profile → REPLAY ID card → app
- [x] Permanent REPLAY ID (never regenerated)
- [x] Migration in Settings → Import & Migration (merge, plus replace after a safety copy); Kurox path kept
- [x] ETC Account code (username and password, recovery codes, RLS, Edge Functions); Google sign-in removed
- [x] Discord code with REPLAY's own identity (OAuth, PKCE)
- [x] REPLAY Intelligence: session-anchored autoplay, continuity modes, feedback chips, privacy controls
- [x] Mixes: Daylist, Romance, Calm & Relax, Super Mix, Mix 1, Mix 2, mood mixes
- [x] Screens: Home, Profile, Library, Search tiles, Now Playing (REPLAY style), Up Next, Lyrics page
- [x] Dynamic artwork accents (400 ms) on REPLAY screens
- [x] Motion level: Battery Saver, thermal status, Android animation setting (`etc/perf/ReplayMotion.kt`)

### Tested (automated, off-device)
- [x] FAST Kotlin compile: passed (`build-output/replay6-compile-4.log`)
- [x] Unit tests: 447 run, 443 passed. All 13 REPLAY tests pass; 4 failures in unchanged Mochy code
      (`replay6-unit-tests.log`)
- [x] Merge SQL: 17/17 (`replay6-merge-sql-test.log`)
- [x] Edge Functions parse: 5/5 (`replay6-edge-syntax.log`)
- [ ] Lint (`replay6-lint.log`): **not finished.** Claude Code stopped it twice because the PC ran critically low on memory (it was still in the Kotlin compile step, about 30 min in)

### Remaining
- [ ] Lint: not run (two attempts stopped for low memory); optional, run on its own later
- [x] All 10 reference images checked against the screens (Home, Welcome, profile creation, REPLAY ID card, Profile, Library, Search, Lyrics, Now Playing, icon). There's no Settings reference: Settings keeps Mochy's layout, REPLAY-branded, with the REPLAY sections
- [x] Regression compile: inside the final build
- [x] Committed phase 6 (`22ff0218`)
- [x] Final FAST build → `build-output/REPLAY-fast.apk`, SHA-256 `feaf0477…` (phase 5 backed up as `REPLAY-fast-phase5-backup.apk`)
- [x] APK verified: package, label, v2 signature, not debuggable, baseline profile, phase 6 classes, legal texts
- [x] PERFORMANCE-REPORT.md
- [x] BUILD-REPORT.md; update TEST-REPORT.md with lint and build results
- [ ] Older-phone testing: **only after explicit authorisation** (`reports/PHYSICAL-DEVICE-TESTS.md`)

### Blocked by external configuration (ETC Labs must provide)
- Supabase project (URL and anon key), three migrations, four Edge Functions: ETC Account, Cloud, Kurox, deletion
- REPLAY's Discord application (`DISCORD_CLIENT_ID`)
- Optional: Google Android OAuth client for Drive backup; website and other links; release keystore
- Steps: `docs/etc/CONFIGURATION.md`

### Awaiting physical-device verification
- Everything visual and interactive, real autoplay continuity, real Mochy export migration, battery, heat and frames.
  The checklist is in `reports/PHYSICAL-DEVICE-TESTS.md`.

## Known issues
- 4 failing unit tests in upstream Mochy code (ModuleSecurity, Crossmix, SkinParser, AgslTranspiler); not changed by REPLAY.
- No emulator available (no system image or command-line tools installed).
- `etc/migration/MochyMigrationPage.kt` is unused (the old first-run page), left in place.

## Reports
`reports/`: RECOMMENDATION-REPORT.md, MIGRATION-REPORT.md, INTEGRATION-REPORT.md, TEST-REPORT.md,
PHYSICAL-DEVICE-TESTS.md. BUILD-REPORT.md and PERFORMANCE-REPORT.md are written after the final build.

## Phase 7 (14 Dec 2026): Supabase and Discord configured
- **Supabase** project "Replay" (`vlhmdthqjotjxopoarnv`).
  - URL and publishable key are in `local.properties` (git-ignored): `ETC_SUPABASE_URL`, `ETC_SUPABASE_ANON_KEY`.
  - The CLI is at `G:/DevTools/supabase-cli/supabase.exe` (3.6.0, checksum verified), signed in by ETC Labs and
    linked (`supabase/.temp`, git-ignored).
  - 6 migrations applied (3 new: hardening, service_role grants, search path). 4 Edge Functions deployed with
    `--use-api --no-verify-jwt --yes` (the CLI needs `--yes` in agent mode).
  - Live suite: `python -I tools/etc/test_supabase_live.py`. **72/72 passed** (`build-output/replay7-supabase-live-3.log`);
    its test users are deleted afterwards.
  - Security advisor: 0 search-path warnings. 6 SECURITY DEFINER warnings, all deliberate and scoped to the caller.
- **Discord**: `DISCORD_CLIENT_ID=1581739037344014497` in `local.properties`.
  - A PC check suggests Public Client is on.
  - The redirect and Social SDK settings must be confirmed by ETC Labs in the portal.
  - Rich Presence has not been verified on a real client.
  - REPLAY uses its own gateway connection, not Discord's documented Social SDK library; see INTEGRATION-REPORT.md.
- **Contact email** changed to etcofficials28@gmail.com (EtcBrand, Terms, Privacy).
- **Lint** ran for the first time (`build-output/replay7-lint.log`): 12 errors in REPLAY code, all fixed. The rest is Mochy's.
- **Inherited tests:**
  - ModuleSecurity: fixed in code (`youtube_login` added to the sensitive routes).
  - SkinParser: stale assertion updated (the code clamps to 200 on purpose).
  - Crossmix and AGSL: left unchanged and documented (a test/code disagreement inside Mochy, and a test input
    flattened by rounding).
- **APK backup:** `REPLAY-fast-phase6-backup.apk` (`feaf0477…`).

## Final master directive (14 Dec 2026), in progress
Order: finish Android → Blend (Android + Windows) → themes/UI → APK → Android release → Windows app → Windows release
→ ETC LAB website → deploy.

- **Blend backend: done and live.**
  - Migrations: `20261216000000_etc_blend.sql`, plus fixes `…000100` and `…000200`.
  - `tools/etc/test_blend_live.py`: **51/51** (`build-output/replay8-blend-live-3.log`).
  - Spec: `docs/etc/BLEND.md`.
- **Blend Android: written.** `etc/blend/` (BlendRepository, BlendTaste, BlendScreens); routes; Home and Profile
  entries; Settings; the `replay://blend/CODE` deep link; refresh during the cloud sync worker.
- **Themes Android: written.** `etc/theme/ReplayThemes.kt`:
  - Midnight Dark, Midnight Light, Emerald, AMOLED Black, Vinyl Dusk, System;
  - Material scheme and REPLAY screens use the tokens; spec in `docs/etc/THEMES.md`;
  - limitation: Mochy's dark-only screens stay dark in Midnight Light.
- **Android compile** with Blend and themes: `build-output/replay8-compile-1.log` (running; then fix errors, then
  the FAST build).
- **Unit tests** (before Blend and themes): 445/447; the 2 failures are documented upstream ones (Crossmix, AGSL).
- **Windows app: written, not yet compiled.** `desktop/` (Compose for Desktop 1.11.1, Kotlin 2.3.10):
  - account, cloud library with an offline queue, Blend, search and playback (yt-dlp + ffmpeg), lyrics (LRCLIB),
    Discord IPC, themes, shortcuts;
  - installer: `desktop/packaging/replay.iss` (Inno Setup);
  - yt-dlp 2026.12.12 (checksum verified) and ffmpeg are in `desktop/appResources/windows/bin` (git-ignored);
  - running the downloaded yt-dlp on this PC was **denied by the permission system**, so Windows search and
    playback can't be tested here.
- **ETC LAB website: written; local build OK.** `G:\ETC-LAB`:
  - catalog JSON, `scripts/build.mjs`, `src/assets`, Pages workflow;
  - the local build pulled the real releases; all 7 download links return 200;
  - REPLAY appears once its repository is published.

## State at the end of this session (14 Dec 2026, directive complete)
- **Android APK built** (`replay-fast-build-11.log`): `build-output/REPLAY-fast.apk`, SHA-256 `a6ca822f…0997`.
  Phase 6 is kept as `REPLAY-fast-phase6-backup.apk`.
- **Android release:** https://github.com/etcofficials/REPLAY/releases/tag/android-v1.0.0-beta (pre-release; the
  downloaded APK matches the SHA-256).
- **Windows app built** (`replay-desktop-build-4.log`) and checked on this PC: it launches, renders, switches themes
  and keeps them; creates an account and shows recovery codes; keeps the sign-in after a restart; creates a Blend,
  makes a code, and a second account joins. The test accounts and Blend were deleted afterwards.
  - Two bugs found and fixed: emoji glyphs replaced by vectors; recovery codes were never shown.
  - Not tested: search and playback (yt-dlp execution denied), lyrics, Discord, running the installer.
- **Windows release:** https://github.com/etcofficials/REPLAY/releases/tag/windows-v1.0.0-beta (installer, portable
  ZIP, SHA256SUMS; the downloads match).
- **ETC LAB** now offers each platform's newest download (`scripts/build.mjs`). Live: all 10 download buttons return
  200, REPLAY's three included.
- REPLAY source: https://github.com/etcofficials/REPLAY (`etc-music` pushed as `main`). Work branch is `etc-music`;
  local `main` is upstream Mochy.

## Next steps (optional)
1. Physical-device testing, only after the user authorises a test phone (never the primary Galaxy A36).
2. Lint on the Blend and theme code: `.\gradlew.bat :app:lintArm64FossFast` (needs a lot of memory).
3. Windows search and playback test, once running yt-dlp on this PC is allowed.
4. Discord portal: add the redirect `discord-1581739037344014497:/authorize/callback`; confirm Public Client and the
   Social SDK. Supabase: turn off "Allow new users to sign up" for email.

## Final build (14 Dec 2026)
- **Since the Windows release:**
  - setup sign-in and registration with a password;
  - reserved vs taken usernames (`etc_username_status`);
  - the Discord OAuth transaction fix;
  - the home, Search, Settings, Profile and lyrics redesigns.
  - Reports: `reports/AUTH-DISCORD-FIX-REPORT.md`, `HOME-REDESIGN-REPORT.md`, `UI-REDESIGN-REPORT.md`.
- **QA:** unit tests 460/462 (2 inherited failures); live tests 72/72, 42/42, 51/51. Reports:
  `reports/FINAL-QA-REPORT.md`, `FINAL-SECURITY-REPORT.md`, `FINAL-PERFORMANCE-REPORT.md` (code-level only, no device
  measurements), `FINAL-RELEASE-REPORT.md`.
- **Final APK:** `build-output/REPLAY-final.apk`.
  - Release build type (R8), 41,592,045 bytes, SHA-256 `2f5bdd15…5fad`.
  - **Debug-signed**: no release key is configured.
  - **Not yet run on a device.**
- **Next:**
  1. Test `REPLAY-final.apk` on an authorised test phone (not the A36), including Discord linking.
  2. Configure a release keystore for store releases.
  3. Take the device measurements in the performance report.

## Phone-test bug fixes (14 Dec 2026). No APK until ETC Labs confirms
Reported from a real phone. Root causes were found in the source; no phone or Logcat was available here.

1. **Mix pages (e.g. Chill) loading for ever.**
   - Root cause: `ReplayMixes.get()` held one `Mutex` across the whole making of a mix. Super Mix calls `get()` for
     Mix 2 while being made, and the mutex isn't re-entrant, so it waited on itself for ever. With enough history,
     Home started Super Mix and every later mix page (Chill, Focus, moods, AI playlists) waited for ever.
   - Fix: `SingleFlight` (the lock is held only to look up the running job; the same key at once is made once); a
     45 s timeout; `MixResult` (`Ready` / `NotEnough` / `Failed`); failures aren't cached; the mix page shows
     "Couldn't make this mix" with Try again instead of loading for ever.
2. **New releases: "Check your connection" for every failure.**
   - Root cause: the catalogue source returns an empty list when a call isn't supported or doesn't decode
     (`BridgedModule.decodeOrDefault`), and Home showed the same connection message for any failure.
   - Fix: three real catalogue sources in turn (new-albums list, then Explore's new releases, then a new-release shelf
     on the home feed), each album once (`firstReleases`); the real reason shown (no connection, source error, or
     nothing to show); each failure logged.
   - Still needed: a phone log showing why the source's new-albums call fails on that phone.
3. **See More crashing Home.**
   - Root cause 1: New Releases' "See All" (and Explore's) went to the route `new_release`, which had **no page**,
     so navigation throws `IllegalArgumentException` and the app crashes.
   - Root cause 2 (likely when scrolling): catalogue shelves, Made for You's catalogue playlists and catalogue-picked
     suggestions could hold the same item twice, and a repeated key crashes a lazy row.
   - Fix: a New Releases page (`etc/home/NewReleasesScreen.kt`: grid, loading, error with Try again) registered as
     `new_release`; duplicates removed (`buildShelves`, `distinctBy`).
- **Regression tests (`HomeBugfixTest`, 10 tests):**
  - re-entrant and concurrent mix making, and a failure retried;
  - new-releases fallback order and the offline / source-error / empty reasons;
  - duplicate albums and playlists;
  - every route Home navigates to being registered.
- **Phone checks still needed:** open Chill and other mixes; New Releases (and its message if it still fails);
  See All on every section; scroll Home end to end and back.

- **Test results (14 Dec 2026, `:app:testArm64FossDebugUnitTest`, log `build-output/replay14-unit-tests.log`):**
  - 477 tests: 475 passed, 2 failed.
  - `HomeBugfixTest` 10/10, `DiscordOAuthTransactionsTest` 18/18, `UsernameRulesTest` 5/5.
  - The 2 failures are the known inherited `CrossmixTest` and `AgslTranspilerTest`, unchanged.
  - The app code compiled cleanly.
  - No APK was built, and there was no phone or Logcat test.

## Release: REPLAY for Android 1.2.0 beta (14 Dec 2026)
- **APK:** `build-output/REPLAY-1.2.0-beta.apk`.
  - SHA-256 `bf855e0096b4eb65bdc62256ec2ee4478dbbdbe0ed11f4daaedf85aea599d7b2`.
  - Package `com.etclabs.replay`, version 1.2.0-beta (code 82), Android 7.0+ (minSdk 24), arm64, not debuggable.
  - Debug-signed (certificate SHA-256 `5f191730…078f`).
  - `REPLAY-final.apk` and the backups are untouched.
- **Build:**
  - Attempts 2 and 3 were stopped by Claude Code for low memory (in the Kotlin compile, then in R8).
  - Attempt 4 (5 GB heap, 1 worker) succeeded in 9 min 9 s, log `build-output/replay-1.2.0-build-4.log`.
- **Checks:**
  - Unit tests 475/477 (2 inherited failures).
  - **Lint did not finish:** it was stopped after 50 min on its last step, for low memory.
  - Secrets scan of the dex and resources: none found.
  - The bug-fix code and strings are present in the APK.
- **Published:**
  - **GitHub:** commit `3d9ce3ab`, pushed to `etcofficials/REPLAY` main. Pre-release `android-v1.2.0-beta`
    (https://github.com/etcofficials/REPLAY/releases/tag/android-v1.2.0-beta) with the APK and `.sha256`. The
    public download was re-checked: HTTP 200, same SHA-256. The earlier releases are kept.
  - **ETC LAB:** commit `b5cb1ef`, deploy run 49263430378 succeeded.
    https://etcofficials.github.io/etc-lab/software/replay/ shows 1.2.0 beta, its notes and Android 7.0+. The
    Android Download button is `REPLAY-1.2.0-beta.apk` (HTTP 206 on a range request).
- **Known issues:**
  - Android Discord status is unavailable until the Social SDK is turned on for the REPLAY Discord application
    (see `reports/MOCHY-DISCORD-RPC-RESEARCH.md`).
  - Debug-signed.
  - Not tested on a phone (the three fixes need checking on a device).
  - The real cause of New Releases failing on the reporter's phone is still to be confirmed from its new message.
  - Lint not run to completion.

## REPLAY 1.3.0-beta (14 Dec 2026): Discord on Android, Listen Together, recommendations, stability and performance
- **Discord Rich Presence on Android works.** Seen in Discord: Listening to REPLAY, title, artist, cover, elapsed
  time. The `invalid_scope` blocker was application-side and was fixed by the owner's Developer Team and Public Client
  set-up. The connection now stays open through song changes. See reports/FINAL-DISCORD-REPORT.md.
- **Listen Together / Listen with me (new):**
  - Supabase migrations `20261219000000` and `20261219000100`;
  - Android: realtime sync, host and guest screens, privacy switch (off by default), Discord button, invitation links;
  - an ETC LAB invitation page (`/etc-lab/listen/`).
  - Live tests 44/44 and realtime 11/11. On the OPPO: guest join, pause (0.44 s), seek (0.35 s), track change,
    Wi-Fi recovery, end, wrong code, host start and end.
- **Recommendations:** cold-start race fixed (catalogue requests wait for the pack at launch). Two-pool engine
  (personal + discovery, 3:2, at most 2 per artist). New Releases has 5 real sources and a labelled trending
  fallback. Honest error messages. See reports/FINAL-RECOMMENDATION-REPORT.md.
- **Bugs fixed:**
  - tab navigation (Home search bar, Albums/Artists, Profile → Settings, module page);
  - Recently Played not refreshing, and plays not saved to History when the song wasn't in the library;
  - lyrics (stale lyrics after a song change, the line lookup, auto-follow never resuming);
  - New Releases See All crash and mix deadlock (from 1.2.0).
- **Performance (OPPO CPH2179):** idle Home 67 → 8 frames/s, CPU ~100% → ~15% of one core; scroll jank 58% → 9%.
  Release build: cold start 1.57 s, memory 323 MB. Battery not measured (phone charging).
- **Tests:** full run 503 tests. Every failure from this round was fixed and re-run (73/73 for REPLAY, Discord and
  ListenBrainz); 2 inherited failures remain (Crossmix, AgslTranspiler). Lint not run (memory).
- **Open:**
  - the `etcofficials.github.io` App Links repo (creation blocked by the permission check);
  - the Listen with me button seen from a second Discord account;
  - Windows Listen Together;
  - the desktop view of the small logo;
  - debug signing.

## REPLAY 1.4.0 (15 Dec 2026): stable, published. See reports/RELEASE-1.4.0-REPORT.md
- **Audio:** no second player; 2 s of silence between songs, enforced in the engine.
- **Accounts:** a library and personal settings per account (AccountSpaces); nothing deleted; RLS re-audited.
- **Autoplay:** stays with the person's picks (SessionCoherence; no more recent-plays fallback).
- **Theming:** colours ease over ~4.5 s.
- **In-app updates:** official releases only, SHA-256, signer, version code, Android installer.
- **Tests:** 519 unit tests (516 pass; 2 inherited failures; 1 test expectation fixed and re-run 16/16); live 72/72,
  42/42, 44/44, 11/11.
- **Published:** GitHub android-v1.4.0 (Latest) and ETC LAB.
- **No device testing** (owner's instruction).

## REPLAY 1.4.1 (15 Dec 2026): auto-advance fix. See reports/RELEASE-1.4.1-REPORT.md
- Cause: the paused 2 s gap let a locked phone sleep, so the start timer didn't fire. Fixed with a wake lock, a
  sleep-proof GapGate, a catch-up on player events and duplicate protection.
- Published as the stable release android-v1.4.1 with replay-update.json; 1.4.0 users are offered it in-app (checked
  against the live metadata); ETC LAB updated.
- No device testing (none connected). Open: device verification of the fix and of the full in-app update.

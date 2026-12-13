# What ETC Labs changed in the Mochy Music source

Forked from <https://github.com/realidkroo/Mochy-Music>, branch `main`, commit `9c90c46d` (Mochy 10.2.1, build 1321,
11 December 2026), with full history. In `G:\ETC-Music` the Mochy repository is the git remote **`upstream`** and ETC
work is on branch **`etc-music`**. `git diff upstream/main` shows every change below.

## Principles

- **Same app.** No feature, provider, screen, animation or dependency was removed or swapped. No major dependency was
  upgraded. The version stays Mochy's (10.2.1 build 1321) so it's clear which upstream it matches.
- **Internal names stay.** The Kotlin package `com.mochyy.mochymusic`, the `mochy.db` database, the `mochy-transfer`
  export format, `.mochypck`, the `X-Mochy-*` device-link headers, module-look keywords like `"mochy"`, theme and file
  names stay as they were. Packs are compiled against `com.mochyy.mochymusic.module.*`, Mochy exports must stay readable,
  and ETC devices still pair with each other the same way. Only the Android **application id** changed.
- **Credit stays, visibly.** LICENSE, AGENTS.md, CLAUDE.md, GEMINI.md, the README's credits and its "Forking Mochy" block
  are untouched. Credit to Mochy is added in the README (top and credits list), the About screen, the store text,
  NOTICE, `App.kt` and `app/build.gradle.kts`, as AGENTS.md asks.
- **ETC additions live apart**: `app/src/main/kotlin/com/mochyy/mochymusic/etc/`, `res/values/etc_strings.xml`,
  `supabase/`, `docs/etc/`, `tools/etc-rebrand/`, so upstream merges stay easy.

## Identity

| File | Change |
|---|---|
| `app/build.gradle.kts` | credit header; `applicationId` `com.mochy.mochymusic` → `com.etclabs.replay` (namespace unchanged); Discord placeholder scheme `etc-music-discord-unset`; new optional `ETC_*` BuildConfig fields |
| `settings.gradle.kts` | root project name `etc-music` |
| `app/src/main/AndroidManifest.xml` | `replay-backup://` and `replay-modules://` schemes so ETC never catches Mochy's sign-ins; `EtcAuthActivity` for `replay-auth://callback`; comment on the Mochy package query |
| `res/xml/shortcuts.xml`, `src/debug/res/xml/shortcuts.xml` | shortcut target package → ETC ids (the debug one was wrong upstream) |
| `res/xml/backup_rules.xml`, `data_extraction_rules.xml` | ETC session and sync state never backed up or transferred |
| `etc/EtcBrand.kt` (new) | ETC name and configurable links |

## Branding

| File | Change |
|---|---|
| `res/values*/**/*.xml` (39 English files, 272 translation files) | "Mochy" → "REPLAY" where it means this app, by `tools/etc-rebrand/rebrand_strings.py`; upstream-only mentions (Mochy's Bar, Module Store, pack signing key, credits, donation) kept; hand-written text for mixed strings |
| `res/values/etc_strings.xml` (new) | ETC credit, migration, account, cloud and Discord privacy strings |
| `res/drawable/ic_launcher_mark, ic_launcher_foreground, ic_launcher_monochrome, ic_launcher_outline_dark, ic_mochy_mark, mochy_notification, ic_splash_mark, nav_mochy_outline, nav_mochy_filled, mochy_icon` | ETC "E" mark, same file names and coordinate boxes, by `tools/etc-rebrand/make_icons.py` |
| `res/values/ic_launcher_background.xml` | ETC violet `#5B34F2` |
| `res/mipmap-*/ic_launcher*.png`, `tv_banner.png`, `ic_launcher-playstore.png`, `assets/icon.png`, `fastlane/.../icon.png` | rendered ETC icons and TV banner |
| `assets/discord/v1/replay.png` (new) | Discord logo picture |
| `ui/launch/LaunchIntro.kt` | splash-to-home animation draws the ETC mark |
| `ui/screens/update/AboutSheet.kt` | source button opens ETC's source (or says it's Mochy's); "Started life as a fork of Mochy Music by realidkroo" row |
| `App.kt` | credit header; REPLAY Cloud scheduling on start/leave |
| `README.md`, `NOTICE` (new), `fastlane/metadata/android/en-US/*.txt` | ETC description with credit; original README kept below |
| User-visible Kotlin text: `MainActivity.kt`, `backend/CatalogBackend.kt`, `importer/transfer/TransferImport.kt`, `importer/ServiceHistoryArchive.kt`, `modules/pack/sandbox/PackSandboxService.kt`, `modules/web/WebModule.kt`, `link/LinkPairingDoor.kt`, `link/phone/PhoneLinkHost.kt`, `link/phone/PhonePairing.kt`, `link/tv/TvControl.kt`, `link/tv/TvPairing.kt` | messages and device names say REPLAY |
| Folders and tags: `link/phone/ComputerCopy.kt`, `playback/StoragePlaces.kt`, `playback/DownloadExporter.kt`, `playback/ExportTags.kt`, `backup/WebDavCloud.kt` | `Music/REPLAY`, `replay-preserve`, `REPLAY Backups`, vendor tag |
| `backup/BackupNames` in `backup/BackupCloud.kt`, `backup/CloudOAuth.kt` | ETC writes and trims only `replay-backup-*`, so it never deletes a Mochy backup in a shared folder; still lists Mochy's |
| User agents / app names sent to services: `scrobble/ListenBrainzClient.kt`, `api/OpenRouter*.kt`, `eq/autoeq/AutoEqRepository.kt`, `modules/GitHubReleases.kt`, `modules/web/WebModule.kt` | identify as REPLAY |
| `playback/voice/VoiceRequest.kt` | "play … on REPLAY" (and still "on Mochy") |

## Updates

| File | Change |
|---|---|
| `core/updater/GithubUpdates.kt`, `mochyupdater.kt`, `ApkVerifier.kt` | updates come only from `ETC_UPDATE_REPO`; blank means no update checks and no update URL is accepted, so a Mochy release is never offered as REPLAY's |

## Discord

`discord/PresenceText.kt`, `PresenceSettings.kt`, `PresenceActivity.kt`, `PresenceImages.kt`, `DiscordPresence.kt`,
`DiscordGateway.kt`, `DiscordAuth.kt`, `SpinningArtwork.kt`, `UploadedPictures.kt`,
`ui/screens/settings/integrations/discord/DiscordScreen.kt`, `DiscordPreview.kt`, `etc/EtcPreferenceKeys.kt` (new):
REPLAY name, logo and button; buttons without a real page are dropped; privacy switches. Details in
[DISCORD.md](DISCORD.md).

## Migration

`etc/migration/MochyMigrationPage.kt`, `MigrationReport.kt`, `MigrationReportDialog.kt` (new);
`ui/screens/setup/SetupWizardScreen.kt` (new first-start step); `importer/transfer/TransferImport.kt` (report counts);
`MainActivity.kt` (report dialog). Details in [MIGRATION.md](MIGRATION.md).

## REPLAY Account and REPLAY Cloud

`etc/account/*`, `etc/cloud/Supabase.kt`, `etc/sync/*` (new); `ui/screens/NavigationBuilder.kt`,
`ui/screens/settings/SettingsCatalog.kt`, `ui/screens/settings/MochySettingsScreen.kt` (settings entry);
`supabase/migrations/20261212000000_etc_cloud.sql`, `supabase/functions/delete-account/index.ts` (new). Details in
[CLOUD.md](CLOUD.md).

## Tests

`app/src/test/.../security/AppSecurityHardeningTest.kt` (update URLs follow the ETC channel, Mochy's are refused),
`app/src/test/.../scrobble/ListenBrainzClientTest.kt` (player name REPLAY).

## Repository

`.gitignore`: `build-output/` ignored; `docs/etc/` and `tools/etc-rebrand/` tracked (upstream ignores `docs/*` and
`*.py`).

## Deliberately not changed

- `cpp/store_guard.cpp` still only accepts Mochy's package ids: the Module Store key it guards isn't in public code, so
  the store is unavailable to any fork either way.
- The changelog and commit screens still read Mochy's GitHub (they show upstream's history).
- `EssentialPacks.kt` and `ModuleCatalog.kt` still read Mochy's signed essentials list and module catalog, which is
  where the packs Mochy offers during setup come from.
- Mochy's support/donation page, lead-developer credits and contributor list stay Mochy's and are labelled as such.
- fastlane phone screenshots still show Mochy's UI (identical layout, Mochy branding) until ETC screenshots are taken.

## REPLAY phase (after tag `etc-music-phase1`)

Run `git diff etc-music-phase1` for the exact changes. In short:

| Area | Files |
|---|---|
| Identity | `app/build.gradle.kts` (id `com.etclabs.replay`, `ETC_COMMUNITY_URL`), `settings.gradle.kts`, `AndroidManifest.xml` (`replay-*` schemes), `res/xml/shortcuts.xml`, `src/debug/res/xml/shortcuts.xml`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`, `etc/EtcBrand.kt` |
| Strings | `res/values*/**/*.xml` (39 English files + 272 translation files via `tools/etc-rebrand/rebrand_strings.py`), `res/values/etc_strings.xml` |
| Code text and names | the 60 Kotlin files that said ETC Music, ETC Account or ETC Cloud (folders, backup names, user agents, Discord, updater asset names, cloud and account messages) |
| Logo | `tools/etc-rebrand/make_icons.py`; `res/drawable/ic_launcher_*`, `ic_mochy_mark`, `mochy_notification`, `ic_splash_mark`, `nav_mochy_*`, `mochy_icon`; `res/values/ic_launcher_background.xml`; `res/mipmap-*/*.png`; `ic_launcher-playstore.png`; `assets/icon.png`; `assets/discord/v1/replay.png` (replaces `etc-music.png`); fastlane icon |
| Opening animation | `ui/launch/LaunchIntro.kt` |
| Player | `constants/PreferenceKeys.kt` (`FlagshipTransportLayout.REPLAY`), `ui/player/flagship/FlagshipTransport.kt`, `ui/player/PlayerProgressSlider.kt`, `etc/player/ReplayWaveform.kt` (new), defaults in `ui/player/BottomSheetPlayer.kt`, `ui/player/studio/StudioPreviews.kt`, `ui/screens/setup/onboarding/TutorialPlayer.kt`, labels in `ui/player/studio/StudioSheets.kt` |
| Performance & Battery | `etc/settings/PerformanceScreen.kt` (new), `etc/EtcPreferenceKeys.kt`, `etc/sync/EtcCloudSyncWorker.kt` (schedule choice), `App.kt` (start-up check off the main thread), settings entry in `ui/screens/NavigationBuilder.kt`, `ui/screens/settings/SettingsCatalog.kt`, `ui/screens/settings/MochySettingsScreen.kt` |
| Mochy-only services | `modules/browser/ModuleFeed.kt` (`FeedUrl` blank), `ui/screens/settings/ProfileScreen.kt` (community banner only with `ETC_COMMUNITY_URL`) |
| Migration wording | `res/values/etc_strings.xml` ("Switching from Mochy?", "Import Existing Backup"), `etc/migration/MochyMigrationPage.kt` and `MigrationReport.kt` (recognise Mochy 8.x and REPLAY exports) |
| Voice | `playback/voice/VoiceRequest.kt` ("play … on REPLAY") |
| Docs | `README.md`, `NOTICE`, fastlane text, `docs/etc/*` (new `REPLAY.md`, `STATUS.md`) |

## Phase 3 (after tag `replay-phase3-start`)

| File | Change |
|---|---|
| `etc/player/ReplayPlayer.kt` (new) | The REPLAY player style: wordmark, tabs, cover and record, song info, timeline, utility row, Up Next, palette, live-sound loop |
| `etc/player/ReplayWaveform.kt` | Shares its song-shape loader; sleeps between steps; no per-frame allocation; own layer |
| `ui/player/flagship/FlagshipTransport.kt` | `ReplayTransportLook`: the larger play button with a liquid glow and wider chips, used only by the REPLAY style |
| `constants/PreferenceKeys.kt` | `PlayerStyle.REPLAY` (before `MODULE`), first in the selector; `DefaultPlayerStyle` |
| `ui/player/BottomSheetPlayer.kt`, `link/LinkControlRoutes.kt`, `link/LinkSettings.kt`, `ui/screens/gesture/GestureScreen.kt`, `modules/security/ModuleSandbox.kt` | Default style is REPLAY |
| `ui/player/styles/AlternatePlayerStyles.kt` | Draws the REPLAY style |
| `ui/launch/LaunchIntro.kt` | The opening animation uses the drawn wordmark |
| `etc/account/ReplayWelcomePage.kt` (new), `ui/screens/setup/SetupWizardScreen.kt` | Welcome to REPLAY step after the terms |
| `etc/account/EtcLegacy.kt`, `LegacyRestore.kt` (new) | Legacy profile lookup, claim, restore, forget on sign-out |
| `etc/account/EtcAccountScreen.kt`, `EtcAccountViewModel.kt`, `EtcAuthActivity.kt` | Account status, Listening section, Restore a legacy profile; entry point for `EtcLegacy` |
| `ui/screens/settings/ProfileScreen.kt`, `viewmodels/UserProfileViewModel.kt` | All-time listening includes a claimed legacy total |
| `etc/sync/EtcCloudSync.kt` | Whole listening history uploaded |
| `res/xml/backup_rules.xml`, `data_extraction_rules.xml` | `etc_legacy.xml` never leaves the phone |
| `res/values/etc_strings.xml` | Player, welcome, account and legacy strings |
| `res/font/playfair_display.ttf` (new), `assets/licenses/third_party_notices.txt` | Playfair Display, SIL OFL 1.1 |
| `supabase/migrations/20261213000000_replay_legacy_profiles.sql` (new) | Legacy profiles, claim attempts, server functions, listening total |
| `supabase/provision/provision_legacy_profile.py`, `reset_legacy_lock.sql` (new) | Provisioning (hash only) and lock reset |
| `src/fast/res/` (new, before this phase) | "REPLAY Fast" label and shortcut target for the fast build type |

## Phase 4 (after tag `replay-phase4-start`)

| File | Change |
|---|---|
| `etc/player/ReplayUpNext.kt` (new; moved out of `ReplayPlayer.kt`) | Up Next panel: drag up into the queue, which scrolls in place with the current song highlighted, tap to play, reorder by handle (`PlayerConnection.moveQueueItem`, shuffle-aware); drag down, pull down at the list top, or press back to fold it |
| `etc/player/ReplayPlayer.kt` | Background drawn in two full-screen layers instead of four (no solid fill under the opaque backdrop; veil drawn in the quarter-size pools layer) |
| `app/build.gradle.kts` | FAST build: application id `com.etclabs.replay` (no `.fast` suffix); Google Drive backup code and `play-services-auth` as in debug |
| `app/src/fast/res/` (removed), `app/src/debug/res/values/app_name.xml` | Launcher label "REPLAY" for every build |
| `viewmodels/TransferViewModel.kt` | Export file is named `replay-export-<date>.zip` |
| `ui/screens/settings/ProfileScreen.kt` | The "10 Beta" version card becomes a clean version row (REPLAY, version and build, update pill); new **Connect with ETC Labs** section (email, Instagram); order: about REPLAY, version, app info & contributors, Connect with ETC Labs, community, support |
| `etc/EtcBrand.kt` | ETC Labs' contact email and Instagram |
| `res/drawable/etc_mail.xml`, `etc_instagram.xml` (new) | Contact icons |
| `etc/settings/EtcConfigCards.kt` (new) | "Awaiting configuration" cards for Discord and Google |
| `ui/screens/settings/integrations/discord/DiscordScreen.kt`, `res/values/settings_extra_strings.xml` | Without REPLAY's Discord app: only the awaiting card. With it: the preview shows real playback only |
| `etc/account/ReplayWelcomePage.kt`, `EtcAccountScreen.kt` | No Google button when there's no REPLAY Cloud project; the awaiting card instead, and guest is the way on |

## Phase 6 (after commit `c69f5682`)

| File | Change |
|---|---|
| `MainActivity.kt`, `ui/screens/update/AboutSheet.kt`, `UpdateSheet.kt`, `ui/tv/TvMochyScreen.kt`, `ui/screens/settings/devspace/DevProfiles.kt`, `ui/screens/settings/ProfileScreen.kt` | Mochy's donation, rating and support prompts and their triggers removed; About's Terms and Privacy open REPLAY's documents |
| Many UI files | Remaining visible "Mochy" text changed to "REPLAY" (internal names unchanged, as before) |
| `ui/screens/setup/WelcomeStep.kt`, `setup/onboarding/TermsPage.kt`, `OnboardingPages.kt`, `ProfileIdCard.kt`, `CardMoments.kt`, `SetupWizardScreen.kt` | First run: Welcome → REPLAY Terms & Privacy → profile (username rules, availability, photo, live preview) → REPLAY ID card → app; no migration page |
| `etc/legal/LegalDocs.kt` (new), `res/raw/replay_terms.txt`, `replay_privacy.txt` | Versioned REPLAY Terms (v2) and Privacy Policy (v1), viewer, re-acceptance gate |
| `viewmodels/OnboardingViewModel.kt` | The REPLAY ID and join date are written once and never regenerated |
| `etc/migration/LibraryMerge.kt`, `MigrationScreen.kt` (new) | Settings → Import & Migration: merge (never replaces) or confirmed replace after a safety copy |
| `etc/account/*`, `supabase/migrations/20261214000000_etc_account.sql`, `supabase/functions/account-*` | ETC Account with username and password only, recovery codes, rate limits; Google sign-in removed |
| `etc/intel/*` (new), `playback/MusicService.kt` | REPLAY Intelligence: session-anchored autoplay with continuity modes, feedback, mixes, moods, privacy controls |
| `etc/home/ReplayHome.kt` (new), `constants/PreferenceKeys.kt`, `ui/screens/HomeScreen.kt` | REPLAY Home (default home style; Mochy's styles remain) |
| `etc/profile/ReplayProfileScreen.kt` (new) | Profile page: photo, username, REPLAY ID with copy, Edit Profile, optional details, listening stats, About Me |
| `etc/library/ReplayLibrary.kt` (new), `ui/screens/NavigationBuilder.kt` | REPLAY Library page; Mochy's library page kept as `library_classic` |
| `ui/screens/search/SearchScreen.kt` | Explore tiles three to a row |
| `etc/player/ReplayLyricsPage.kt` (new), `ReplayPlayer.kt` | REPLAY lyrics page opened from the player's Lyrics tab |
| `etc/perf/ReplayMotion.kt` (new) | Decorative motion follows Battery Saver, thermal status and Android's animation setting |
| `tools/etc/test_library_merge_sql.py` (new) | Off-device check of the merge SQL |
| `reports/` (new) | Phase 6 reports |

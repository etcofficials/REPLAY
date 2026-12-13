# REPLAY status

Honest state of the project. "Built" means it compiles into the APK. "Seen working" means it was watched running on
a real phone. Nothing is listed as working that wasn't watched.

## Builds

| Build | Result | Output |
|---|---|---|
| Upstream Mochy 10.2.1, unmodified (environment check) | built | `build-output/baseline-upstream-build.log` |
| ETC Music debug (previous phase) | built, installed on a Galaxy A36 (Android 17) | `build-output/ETC-Music-10.2.1-arm64-foss-debug-build2.apk` |
| REPLAY debug, arm64, FOSS flavour | **built** 12 Dec 2026 22:20 (35 min, no compile errors), package `com.etclabs.replay.debug`, label "REPLAY Debug", v2-signed with the debug key, SHA-256 `4fc3dcc1e6d1b939d52bf46d70620f20ffc978614fe39ff39eb98485b6fb627d` | `build-output/REPLAY-debug.apk` (log `build-output/replay-build-1.log`) |
| REPLAY fast, arm64, FOSS flavour | **built** 13 Dec 2026 06:39 (40 min, no compile errors), package `com.etclabs.replay.fast`, label "REPLAY Fast", not debuggable, profileable, baseline profile included, no R8, v2-signed with the debug key, SHA-256 `ea1f96a05ee8ee76a4ee92b02424693beaac0c49ac13f3c0d77426a359bea68c` | `build-output/REPLAY-fast-phase2-backup.apk` (log `build-output/replay-fast-build-1.log`) |
| REPLAY phase 3 fast, arm64, FOSS flavour | **built** 13 Dec 2026 07:52 (16 min), package `com.etclabs.replay.fast`, label "REPLAY Fast", not debuggable, profileable, baseline profile included, v2-signed with the debug key, SHA-256 `35256ec6331fa77193c914afa1b9e1798301c6df54ed6d58d206d93332163a46` | `build-output/REPLAY-fast-phase3-backup.apk` (log `build-output/replay-fast-build-3.log`); the phase 2 fast APK is kept as `REPLAY-fast-phase2-backup.apk` |
| REPLAY phase 4 FAST, arm64, FOSS flavour | **built** 13 Dec 2026 09:15 (22 min, no compile errors), package `com.etclabs.replay`, label "REPLAY", not debuggable, baseline profile included, v2-signed with the debug key, SHA-256 `783c1f54b5e552c2d02f3bb4c2c785af9f87242aa94faa2afba570a46ae4464c` | `build-output/REPLAY-fast.apk` (log `build-output/replay-fast-build-4.log`); phase 3 FAST kept as `REPLAY-fast-phase3-backup.apk` |
| REPLAY phase 6 FAST, arm64, FOSS flavour | **built** 13 Dec 2026 23:29, package `com.etclabs.replay`, label "REPLAY", not debuggable, profileable, baseline profile included, v2-signed with the debug key, 71,850,758 bytes, SHA-256 `feaf0477e4ec829b6849b53c498590cc7ae2987166455535bc1101ad9686fe03`; lint not run (low memory) | `build-output/REPLAY-fast.apk` (log `build-output/replay-fast-build-8.log`); phase 5 kept as `REPLAY-fast-phase5-backup.apk`. Details: `reports/BUILD-REPORT.md` |

The REPLAY APKs were built only. On ETC Labs' instruction they were **not installed or run on any device** in this phase.
The fast build is the one to judge smoothness on; it installs next to the debug build as a separate app.

## Seen working (ETC Music build, previous phase, Galaxy A36 / Android 17)

- Installs next to Mochy 8.5.2 as its own app; cold start 2.1 s (debug build) with no crash
- New launcher/in-app mark, rebranded terms, the first-start migration screen, the system file picker opening from it,
  "Continue without importing" back into Mochy's normal setup

These were seen before the REPLAY rename; the REPLAY build changes their names, icon and wording.

## Built, not yet seen working

| Area | What's needed to check it |
|---|---|
| REPLAY name, icon, splash and opening animation | install `REPLAY-debug.apk` and launch it a few times (cold and warm) |
| REPLAY player style (phase 3): header, tabs, cover, song info, live-spectrum timeline, controls, utility row, Up Next | open the player in `REPLAY-fast.apk`; try each tab and button, seek by tap and drag, expand Up Next, change songs, turn the phone sideways |
| Live spectrum on the timeline | play a streamed song with audio offload off; the crest should move with the music. With offload on, or for a format the analyser can't read, it shows the song's shape instead |
| Welcome to REPLAY page | fresh install: after the terms, *Continue as guest* goes on; *Continue with Google* needs the Supabase setup |
| Legacy profile restore (Kurox) | needs the Supabase project and the provisioning script run once ([CLOUD.md](CLOUD.md#reserved-legacy-profiles-kurox)) |
| Flagship's REPLAY control row and waveform (phase 2) | pick the Flagship style in the player selector |
| Search, streaming and playback through the essentials pack | needs a network; untouched upstream code |
| Background playback, media notification, lock screen | untouched upstream code; check with the screen off |
| Mochy → REPLAY import | export from Mochy (Settings → Storage → Export user data), import it on REPLAY's first screen, read the report |
| REPLAY Account (Google) and REPLAY Cloud sync | needs a Supabase project, its URL and anon key in `local.properties`, the Google provider and `replay-auth://callback` set up ([CLOUD.md](CLOUD.md)) |
| Discord status | needs REPLAY's Discord application id in `DISCORD_CLIENT_ID` ([DISCORD.md](DISCORD.md)); check from a second account that the status shows |
| Performance & Battery settings | open Settings → Performance & Battery |
| Performance | no measurements yet; method in [REPLAY.md](REPLAY.md#5-performance) |

## Known issues and limits

- **REPLAY can't update Mochy in place.** Android requires the same app id and signing key; Mochy's keys are private
  to its maintainer. REPLAY installs next to Mochy and imports its export instead ([MIGRATION.md](MIGRATION.md)).
- **Debug builds are slow by design** (debuggable, no baseline profile). Judge smoothness on the `fast` or `release`
  build type.
- **No performance measurements** were taken in this phase (no device access). Nothing in the docs claims a speed-up.
- **The essentials pack's source isn't in the repository** (Mochy ships it as a signed binary). Get its source and
  licence from upstream before distributing REPLAY publicly, or leave it out of distributed builds.
- **Mochy's Module Store and module feed are off** in REPLAY; they only ever worked in official Mochy builds.
- The REPLAY player style's landscape layout is a simpler two-column arrangement than the portrait design.
- Google sign-in uses the browser (Supabase OAuth with PKCE), not Google's in-app Credential Manager sheet, because
  the FOSS build has no Play services.
- The Discord Social SDK (Discord's C++ SDK) isn't integrated; REPLAY keeps Mochy's official OAuth2 presence route
  ([DISCORD.md](DISCORD.md)).
- Mochy-export import isn't covered by unit tests: the importer needs Android's SQLite and JSON, and this project's
  unit tests run without an Android runtime.
- The FAST and debug APKs are signed with the local debug key. They're for testing, not for distribution; a public
  release needs ETC Labs' own release key in `local.properties`.
- The waveform shows real loudness only for songs Mochy's crossmix engine has analysed (it analyses songs when
  transitions/automix are in use); other songs get a decorative, stable shape.
- fastlane phone screenshots still show Mochy's UI until REPLAY screenshots are taken.
- The phone used for testing may still have the earlier ETC Music debug app (`com.etclabs.etcmusic.debug`); it's a
  separate app and can be uninstalled.
- Mochy's changelog and commit screens still read Mochy's GitHub history.

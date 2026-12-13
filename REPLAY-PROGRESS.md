# REPLAY progress (resume point)

Last updated: 13 Dec 2026, phase 6, autonomous run.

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
- [ ] Lint result: fix anything new in REPLAY code
- [x] All 10 reference images checked against the screens (Home, Welcome, profile creation, REPLAY ID card, Profile, Library, Search, Lyrics, Now Playing, icon). There's no Settings reference: Settings keeps Mochy's layout, REPLAY-branded, with the REPLAY sections
- [ ] Regression compile and unit tests after any further change
- [x] Committed phase 6 (`22ff0218`)
- [ ] Final FAST build → `build-output/REPLAY-fast.apk` (phase 5 is already backed up as `REPLAY-fast-phase5-backup.apk`)
- [ ] Verify the APK: package `com.etclabs.replay`, label REPLAY, signature, SHA-256, size
- [x] PERFORMANCE-REPORT.md
- [ ] BUILD-REPORT.md; update TEST-REPORT.md with lint and build results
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

## Exact next step (memory permitting: close other apps first; run ONE Gradle job at a time)
Build attempt 7 (lint plus assemble together, log `build-output/replay-fast-build-7.log`) got through the Kotlin compile
and dexing, then Claude Code killed it at `mergeDexArm64FossFast` for low system memory. Those steps are now cached, so
the next run starts from merging. Lint never got to run; its analysis is the most memory-hungry step.
1. Build alone, without lint: `./gradlew :app:assembleArm64FossFast --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process > build-output/replay-fast-build-8.log`,
   then copy `app/build/outputs/apk/arm64Foss/fast/app-arm64-foss-fast.apk` to `build-output/REPLAY-fast.apk`
   (the phase 5 APK is already backed up as `REPLAY-fast-phase5-backup.apk`; the APK in outputs dated 10:10 is still phase 5).
2. Lint afterwards, if memory allows (`:app:lintArm64FossFast`); otherwise record it as not run.
3. Verify the APK (aapt2 dump badging: package and label; apksigner verify; sha256sum; size), then write BUILD-REPORT.md and
   fill in the lint and build rows of TEST-REPORT.md. PERFORMANCE-REPORT.md is written.
   PERFORMANCE-REPORT.md, and fill in the lint and build rows of TEST-REPORT.md.

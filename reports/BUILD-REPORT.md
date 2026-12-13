# REPLAY build report

13 Dec 2026, phase 6 final FAST build.

## The APK

| Item | Value |
|---|---|
| File | `G:\ETC-Music\build-output\REPLAY-fast.apk` |
| Built | 13 Dec 2026 23:29, `:app:assembleArm64FossFast` (log `build-output/replay-fast-build-8.log`: BUILD SUCCESSFUL in 22 min, 13 tasks run, 103 up to date from attempt 7) |
| Size | 71,850,758 bytes (68.5 MiB); phase 5 was 71,543,825 bytes |
| SHA-256 | `feaf0477e4ec829b6849b53c498590cc7ae2987166455535bc1101ad9686fe03` |
| Package | `com.etclabs.replay` |
| Launcher label | REPLAY |
| Version | 10.2.1 build#1321 (versionCode 81). Mochy's version is kept on purpose, so it's clear which upstream it matches. |
| Target / compile SDK | 37 |
| Native code | arm64-v8a |
| Debuggable | no |
| Profileable | yes (for measuring on a phone) |
| Baseline profile | included (`assets/dexopt/baseline.prof`) |
| Signature | APK Signature Scheme v2, **debug key**. Fine for testing; a public release needs ETC Labs' release keystore. |
| Previous APK | phase 5 kept as `build-output/REPLAY-fast-phase5-backup.apk` (SHA-256 `db3c0c45…`). Older backups untouched. |

Checked in the APK with `aapt2 dump badging`, `aapt2 dump resources`, `apksigner verify` and a scan of the dex files:

| Check | Result |
|---|---|
| Phase 6 code present: Home, Profile, Library, lyrics page, motion level, REPLAY Intelligence, library merge, legal documents, ETC Account | present |
| REPLAY Terms and Privacy Policy texts (`raw/replay_terms`, `raw/replay_privacy`) | present (resource file names are shortened by the build) |
| Mochy's donation prompt | its class is still compiled in, but nothing calls it: no call site in the source |
| No credentials | the Supabase and Discord settings are empty, because none exist yet. No service-role key or recovery code is in the source or the APK. |

## Steps before the build

| Step | Result |
|---|---|
| Kotlin compile, all phase 6 code | passed (`replay6-compile-4.log`; then again inside attempts 7 and 8) |
| Unit tests | 447 run, 443 passed; all 13 REPLAY tests passed; 4 failures in unchanged Mochy code ([TEST-REPORT.md](TEST-REPORT.md)) |
| Merge SQL check | 17/17 |
| Edge Function syntax | 5/5 |
| Lint | **not run.** Claude Code stopped two attempts because the PC ran critically low on memory (lint needs a 6 GB Gradle heap on a 12 GB PC with other apps open). So the APK was built without lint, by agreement. Lint can be run on its own later: `./gradlew :app:lintArm64FossFast`. |

## Build attempts this phase

| Attempt | Outcome |
|---|---|
| Compile checks 1–4 | 2 and 3 failed on strings added mid-compile and one import; fixed; 4 passed |
| Unit tests, run 1 | stopped by Claude Code for low memory |
| Unit tests on the FAST variant | not possible: that variant has no unit test task |
| Unit tests, debug variant | completed (above) |
| Lint, alone | stopped for low memory |
| Lint plus assemble (attempt 7) | compile and dexing done, then stopped for low memory at dex merging |
| Assemble alone (attempt 8) | **succeeded** |

## How to rebuild

```
cd G:\ETC-Music
set JAVA_HOME=G:\DevTools\jdk-21
set GRADLE_USER_HOME=G:\Gradle\.gradle
gradlew.bat :app:assembleArm64FossFast --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process
```

The output is `app/build/outputs/apk/arm64Foss/fast/app-arm64-foss-fast.apk`. Close memory-heavy apps first.

## Not done

- **Not installed on any phone.** No test phone has been authorised, and the primary Galaxy A36 is off limits.
- No emulator run: no system image is installed.

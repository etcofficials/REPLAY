# REPLAY build report

14 Dec 2026, FAST build with REPLAY Blend and themes (phase 8).

## The APK

| Item | Value |
|---|---|
| File | `G:\ETC-Music\build-output\REPLAY-fast.apk` |
| Built | 14 Dec 2026 07:12, `:app:assembleArm64FossFast` (log `build-output/replay-fast-build-11.log`: BUILD SUCCESSFUL in 21 min 18 s, 13 tasks run, 103 up to date) |
| Size | 71,985,846 bytes (68.7 MiB); phase 6 was 71,850,758 bytes |
| SHA-256 | `a6ca822ff2ae82f03a5e9c9d42d6042079a3066f335e74fbb7ab763978970997` |
| Package | `com.etclabs.replay` |
| Launcher label | REPLAY |
| Version | 10.2.1 build#1321 (versionCode 81). Mochy's version is kept on purpose, so it's clear which upstream it matches. |
| Min / target / compile SDK | 24 (Android 7.0) / 37 / 37 |
| Native code | arm64-v8a |
| Baseline profile | included |
| Signature | APK Signature Scheme v2, **debug key** (`CN=Android Debug`, SHA-256 `5f191730…7c54078f`). Fine for testing; a public store release needs ETC Labs' release keystore. |
| Previous APK | phase 6 kept as `build-output/REPLAY-fast-phase6-backup.apk` (SHA-256 `feaf0477…`, checked identical to the old `REPLAY-fast.apk` before it was replaced). Older backups untouched. |

Checked in the APK with `aapt2 dump badging`, `aapt2 dump xmltree`, `apksigner verify` and a scan of the dex files:

| Check | Result |
|---|---|
| Blend code (`BlendRepository` and screens) | present |
| `replay://blend/<code>` invite link | present in the manifest |
| Discord OAuth callback (`discord-1581739037344014497`) | present in the manifest |
| Supabase project URL (public) | present |
| Contact email `etcofficials28@gmail.com` | present; the old address is absent |
| No secrets | no `sb_secret_` or `service_role` strings in the dex files; no keystore inside the APK. Only the publishable key and the Discord Application ID, both public by design. |

## Steps before the build

| Step | Result |
|---|---|
| Kotlin compile with Blend and themes | passed (`replay8-compile-1.log`, and again inside this build) |
| Unit tests | 445/447 on the debug variant, run before the Blend and theme code was added. The 2 failures are in unchanged Mochy code ([TEST-REPORT.md](TEST-REPORT.md)). |
| Live backend tests | ETC Account and Cloud 72/72; Blend 51/51 |
| Lint | run once in phase 7; the 12 errors in REPLAY code were fixed. **Not re-run** since Blend and the themes were added. |

## Build attempts this phase

| Attempt | Outcome |
|---|---|
| Compile check (`replay8-compile-1.log`) | succeeded |
| Assemble (attempt 10) | stopped by Claude Code for low memory at dexing |
| Assemble (attempt 11) | **succeeded** |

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

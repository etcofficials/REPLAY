# REPLAY for Android 1.2.0 beta: release report

**Date:** 14 Dec 2026.

## The APK
| | |
|---|---|
| File | `build-output/REPLAY-1.2.0-beta.apk` (41,610,273 bytes) |
| SHA-256 | `bf855e0096b4eb65bdc62256ec2ee4478dbbdbe0ed11f4daaedf85aea599d7b2` |
| Package / label | `com.etclabs.replay` / REPLAY |
| Version | 1.2.0-beta, version code 82. The previous release reported Mochy's "10.2.1 build#1321" / 81. |
| Android | minSdk 24 (Android 7.0), targetSdk 37, arm64-v8a |
| Debuggable | no |
| Signing | **debug key** (`CN=Android Debug`, certificate SHA-256 `5f191730da61a9911ac43008dddf8715f4756540965e72f18516529d7c54078f`). There's no release keystore yet. |
| zipalign | OK |
| Secrets in the dex and resources | none found (service-role, sb_secret, GitHub tokens, client secrets, private keys, postgres URLs) |

## What's in it
- **Three phone-reported bugs fixed:** endless mix loading (a self-deadlock), New Releases always blaming the
  connection, and See All crashing (a route with no page, plus duplicate keys). Root causes are in
  `REPLAY-PROGRESS.md`.
- The Home motion upgrade and the word-by-word, cover-coloured lyrics.
- Clearer Discord sign-in errors.
- `etcofficials` unreserved.

## Checks run
| Check | Result |
|---|---|
| Unit tests (`testArm64FossDebugUnitTest`) | 477 run, **475 pass**. The 2 failures are the inherited `CrossmixTest` and `AgslTranspilerTest`. `HomeBugfixTest` 10/10, `DiscordOAuthTransactionsTest` 18/18, `UsernameRulesTest` 5/5. |
| Lint (`lintArm64FossDebug`) | **Not finished.** Stopped after about 50 min on its final step because the PC was low on memory. |
| Release build (`assembleArm64FossRelease`, R8) | Succeeded on attempt 4. Attempts 2 and 3 were stopped by Claude Code for low memory. |
| Device testing | **None.** Not installed on any phone. |
| Integration tests | None run (needs a device or emulator). |

## Published
- **GitHub:** pre-release `android-v1.2.0-beta`, public, not a draft, published 2026-12-14T10:17:24Z.
  - Files: `REPLAY-1.2.0-beta.apk` and `.sha256`. The public download returned HTTP 200 and the same SHA-256.
  - Source commit `3d9ce3ab` on `main`.
  - Earlier releases kept: android-v1.1.0-beta, windows-v1.0.0-beta, android-v1.0.0-beta.
- **ETC LAB:** https://etcofficials.github.io/etc-lab/software/replay/ (HTTP 200).
  - Shows the 1.2.0 beta notes and changelog, the new features, and Android 7.0+ arm64.
  - The Android Download button points to the GitHub asset above.
  - Catalogue commit `b5cb1ef`, deploy run 49263430378 (success).
- **Versions match:** APK 1.2.0-beta = tag `android-v1.2.0-beta` = release title = ETC LAB page.

## Known issues
- **Android Discord status:** unavailable until the Social SDK is turned on for the REPLAY Discord application.
- Debug-signed beta.
- The three fixes and the new animations are **not yet checked on a phone**.
- If New Releases still fails on a phone, its message now names the cause (offline, source error, or empty). That
  cause is still to be confirmed.
- The Windows build is unchanged (1.0.0 beta). Its Discord logo change is in the source but not yet released.

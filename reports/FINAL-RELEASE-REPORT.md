# REPLAY final release report

14 Dec 2026.

## The APK
| Item | Value |
|---|---|
| File | `G:\ETC-Music\build-output\REPLAY-final.apk` |
| Build | `:app:assembleArm64FossRelease`: the **release** build type, R8 minify and resource shrinking, PNG crunching (`build-output/replay-final-build-2.log`: BUILD SUCCESSFUL in 31 min 24 s; the first attempt, `replay-final-build-1.log`, was stopped for low memory) |
| Size | 41,592,045 bytes (39.7 MiB); the unminified FAST build was 71,985,846 bytes |
| SHA-256 | `2f5bdd15c8340fc8a2b5f5b29edf0015710448c98fb5c06c07256756a18c5fad` |
| Package | `com.etclabs.replay` |
| Label | REPLAY |
| Version | 10.2.1 build#1321 (versionCode 81): Mochy's version, kept so the upstream is clear |
| Min / target SDK | 24 (Android 7.0) / 37 |
| Native code | arm64-v8a |
| Debuggable | **no** |
| Backup | `allowBackup=false` |
| Signature | APK Signature Scheme v2, verified. **Signed with the debug key** (`CN=Android Debug`, SHA-256 `5f191730…7c54078f`) |
| Zip alignment | verified (`zipalign -c -P 16 4`) |
| Previous APKs | untouched: `REPLAY-fast.apk`, `REPLAY-fast-phase2…6-backup.apk`, `REPLAY-debug.apk` |

### Signing status
**This is not production-signed.** No release keystore is configured (`app/keystore/release.keystore` and its secrets
don't exist), so the release build used the debug key, as the build script does for any build without the key.
That's fine for testing and side-loading. For a store release, ETC Labs needs to:
1. create a release keystore and keep it safe (never in Git);
2. place it at `app/keystore/release.keystore` with its secrets in the local configuration;
3. rebuild.

Phones with the debug-signed REPLAY installed would need to uninstall it before installing a production-signed one.

## Integrity checks on the final APK
| Check | Result |
|---|---|
| `apksigner verify` | verification successful (v2) |
| `aapt2 dump badging` | package, label, version and ABI as above |
| Secrets in dex | no `sb_secret_`, no `service_role`. The only `client_secret` is inside the crash reporter's redaction pattern, which hides such values |
| Keystores or local configuration inside the APK | none |
| Public configuration present | Supabase project URL and publishable key; Discord authorize URL |
| New features present | `etc_username_status`, `account-register`, LRCLIB lyrics search |
| Contact email | `etcofficials28@gmail.com` in the Terms and Privacy texts; the old address absent |

## Not verified
- **The release (R8) build has never been run on a device.** R8 removes and renames code, and a missing keep rule
  only shows when the app runs. Every earlier device-ready build (FAST) was unminified. The project's ProGuard rules
  are inherited from Mochy, which ships R8 release builds, but **please test this APK on a test phone before sharing
  it**: start-up, playback, sign-in, search, Discord.
- No device performance measurements (see the performance report).

## Release checklist
| Step | Status |
|---|---|
| All requested features implemented | yes (see the QA and redesign reports) |
| Unit tests | 460/462 (2 inherited failures) |
| Live backend tests | 72/72, 42/42, 51/51 |
| Security audit | no defects (see the security report) |
| Database migrations applied | yes (`20261217000000_etc_username_status.sql` is the latest) |
| Manifest and permissions reviewed | yes; three inherited permissions flagged for review |
| Package name and version | correct |
| Non-debuggable release build | yes |
| Production signing | **no**: debug key (above) |
| No mock features presented as working | AI playlists are labelled as catalogue-made; sync level is shown honestly; no paid tier advertised |
| Old Mochy branding | only GPL attribution, Mochy's own module store, and About links |
| Device testing | **not done** (no authorised test phone) |

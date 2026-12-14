# REPLAY for Android 1.3.0 beta: release report

14 Dec 2026. The 1.1.0 version of this report is in git history.

| | |
|---|---|
| APK | `build-output/REPLAY-final.apk` (41,690,877 bytes) |
| SHA-256 | `1f71a0e68d8f60369f7e3467781b8eb808bf2127e989c46c3e54efcb4666a78e` |
| Package / version | `com.etclabs.replay`, 1.3.0-beta (code 83), minSdk 24 (Android 7.0), arm64-v8a, not debuggable |
| Signing | debug key, certificate SHA-256 `5f191730da61a9911ac43008dddf8715f4756540965e72f18516529d7c54078f` |
| Checks | zipalign OK; secrets scan of the dex and resources: none; no Discord SDK files |
| Installed and tested | OPPO CPH2179 (Android 10): cold start 1.57 s (1.2.0: 1.59–1.87 s), memory 323 MB (1.2.0: 336 MB). Suggestions and New Releases load on a cold launch; History and Recently Played record plays; Profile → Settings → Home; Listen Together host start and end; privacy switch off by default |
| Source | commit `eb85b2bc` on `etcofficials/REPLAY` main |
| GitHub | https://github.com/etcofficials/REPLAY/releases/tag/android-v1.3.0-beta (pre-release; APK + `.sha256`). The public download returned HTTP 200 and the **same SHA-256**. The earlier releases (Android 1.0.0, 1.1.0, 1.2.0; Windows 1.0.0) are kept |
| ETC LAB | https://etcofficials.github.io/etc-lab/software/replay/: the Android Download is `android-v1.3.0-beta/REPLAY-final.apk` (HTTP 206 on a range request); the page mentions 1.3.0 and Listen Together. Invitation page `/etc-lab/listen/` HTTP 200. Commit `1f9005b`, deploy run 49328392271 (success) |
| Backups kept | `REPLAY-final-1.1.0-beta-backup.apk` (the old REPLAY-final.apk), `REPLAY-1.2.0-beta.apk`, and an unpublished interim build, `REPLAY-1.3.0-beta-prefix-unpublished.apk` |

**See also:**
- `FINAL-QA-REPORT.md`
- `FINAL-PERFORMANCE-REPORT.md` (also covers battery)
- `FINAL-SECURITY-REPORT.md`
- `FINAL-DISCORD-REPORT.md`
- `FINAL-RECOMMENDATION-REPORT.md`

**Open items:**
- The `etcofficials.github.io` root repo for Android App Links: creating it was blocked by the permission check.
- The Listen with me button seen from a second Discord account.
- Windows Listen Together.
- The desktop view of the Discord small logo.
- Release signing.
- Lint.
- A real battery test (unplugged).

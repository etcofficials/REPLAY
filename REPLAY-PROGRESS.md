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

## Discord (14 Dec 2026)
- REPLAY's Discord Application ID `1581739037344014497` was added to `local.properties` as `DISCORD_CLIENT_ID`
  (a public ID; the file is git-ignored). **Not built into an APK yet:** the current `REPLAY-fast.apk` (`feaf0477…`)
  predates it.
- Checked against Discord's docs (docs.discord.com, Social SDK "Mobile", "Account Linking on Mobile", "Setting Rich Presence"):
  - **Match:** redirect `discord-1581739037344014497:/authorize/callback`, PKCE, scopes `openid sdk.social_layer_presence`,
    no client secret in the app.
  - **Difference:** Discord's documented Android route sends presence through the Social SDK library
    (`Client::UpdateRichPresence`). REPLAY (Mochy's code) sends it over its own gateway connection, authenticated with
    the same OAuth token. The docs don't cover that route. It's not a self-bot and uses no user token, but Discord could
    change it. If ETC Labs wants the documented route, the fallback is the Social SDK Android library (downloaded from
    the Developer Portal by ETC Labs).
- Developer Portal settings ETC Labs must set:
  - OAuth2: add the redirect `discord-1581739037344014497:/authorize/callback`; turn on **Public Client** (needed
    because REPLAY has no backend secret).
  - Enable the Social SDK for the application.
  - Optional: a Rich Presence art asset for REPLAY's logo.
- Already covered by the code: presence on play, pause (frozen up to 10 min, or cleared at once with "clear on
  pause"), resume, skip and stop; reconnects with 1 s → 5 min backoff; artwork through external assets; controls in
  Settings → Integrations → Discord.
- **Not verified with a real Discord client.**

## Exact next step
0. Rebuild the FAST APK so it carries the Discord ID (back up `REPLAY-fast.apk` as `REPLAY-fast-phase6-backup.apk` first),
   then update DISCORD.md, CONFIGURATION.md, INTEGRATION-REPORT.md and BUILD-REPORT.md with the above.
Implementation, automated testing and the phase 6 FAST build are complete. What's left:
1. **Older test phone:** only once the user explicitly confirms it's connected and authorised. Run
   `reports/PHYSICAL-DEVICE-TESTS.md`; fix defects; rebuild (back up the current APK first as `REPLAY-fast-phase6-backup.apk`).
2. Optional: lint on its own (`./gradlew :app:lintArm64FossFast`) when memory allows.
3. External setup by ETC Labs (Supabase, Discord), then the real round trips in `docs/etc/CONFIGURATION.md`.

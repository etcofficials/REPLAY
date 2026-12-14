# REPLAY final security and privacy audit

14 Dec 2026. Checked from the source, the live Supabase project and the built APKs. No penetration test was done.

## Secrets
| Check | Result |
|---|---|
| Tracked files scanned for Supabase secret keys, service-role JWTs, client secrets, bot tokens and GitHub tokens | **none found** |
| Keystores or `local.properties` in Git | **none tracked**; `local.properties` is ignored |
| Supabase key in the app | only the **publishable** key (public by design) |
| Service-role key | only in Supabase Edge Function secrets; never in the app or Git |
| Discord | Application ID only (public); **no client secret, no bot token**; OAuth with PKCE (S256) |
| APK dex scan (FAST APK, phase 8) | no `sb_secret_` or `service_role`; re-checked on the final APK (see the release report) |

## Accounts and passwords
- **Passwords:**
  - sent over HTTPS to the account Edge Functions; Supabase Auth stores only its hash;
  - never in profile tables, preferences, the local database or logs;
  - never echoed in errors (checked live: `test_auth_flow_live.py`);
  - policy: 8 to 128 characters, no space at either end, enforced in the app and on the server.
- **Username sign-in:**
  - the username is mapped to the account's sign-in address on the server, with the service role;
  - no client sees another user's email;
  - unknown user and wrong password give the same answer;
  - 10 failures per username per 15 minutes are rate-limited.
- **Recovery:** 8 one-time recovery codes, stored as bcrypt hashes; a used code is refused (live test).
- **Sessions:** sealed with the keystore-backed SecretVault; refresh tokens rotate; sign-out revokes the session
  (live test).
- **Reserved names:** checked on the server; registering one is refused as `username_reserved`.

## Supabase
- **RLS is on for every table.** Profiles are readable only by their owner, and anonymous reads return nothing (live
  tests: 72/72 account and cloud, 42/42 sign-up and sign-in, 51/51 Blend).
- **Security advisor:** only warnings that SECURITY DEFINER functions can be called. Each checks the caller inside
  (membership, ownership).
  - The two callable without signing in are `etc_username_available` and `etc_username_status`, which sign-up
    needs. They reveal only whether a name is free or reserved.
- **Column grants:** clients may update only display name, avatar, cloud-sync flag and updated-at on their profile.
  The REPLAY ID is permanent (trigger).

## Android
- **Backups:** `android:allowBackup="false"`, with data-extraction and backup rules. Tokens and login keys are also
  excluded from REPLAY's own backup and export (`TransferArchive.LoginKeys`).
- **Network:** a network security config is set.
- **Exported components:**
  - launcher, TV, OAuth callback activities, the media service, Android Auto, the media button receiver and widgets,
    as their roles require;
  - `LocalArtworkProvider` is exported for media sessions and Android Auto covers. It's read-only, refuses separators,
    `..` and hidden names, and checks the canonical path stays inside the artwork folder.
- **Discord tokens and OAuth state:** sealed on disk (`SecretPreferences`). Logs carry only the outcome category,
  never the code, state, verifier or token.
- **Permissions:** what playback, casting, widgets, voice and Bluetooth output need.
  - `RECORD_AUDIO` is inherited from Mochy (its audio features). Voice search uses Android's recogniser, which asks
    for its own.
  - `REQUEST_INSTALL_PACKAGES` is inherited, for Mochy's in-app updater.
  - `SYSTEM_ALERT_WINDOW` is inherited (floating lyrics).
  - These are noted for review; none were removed in this pass.
- **Profile privacy:** the optional details (birth date, location) stay on the phone, never sync, and are hidden on
  the profile until the person turns them on.

## Dependency check
**Not run.** No OWASP Dependency-Check or similar tool is installed here. Running one is recommended before a public
store release.

## Open items
- A production signing key isn't configured (see the release report).
- `RECORD_AUDIO`, `REQUEST_INSTALL_PACKAGES` and `SYSTEM_ALERT_WINDOW` should be reviewed for whether REPLAY still
  needs them.
- The Supabase dashboard setting "Allow new users to sign up" (email) should be turned off, so accounts come only
  through `account-register`.

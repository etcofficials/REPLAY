# REPLAY configuration requirements

REPLAY's code for ETC Account (username and password), REPLAY Cloud, the Kurox legacy profile, Discord status and
Google Drive backup is complete and in the APK. Each of them needs an account or registration that only ETC Labs can
create. None of them were invented. Until each is supplied, the app says plainly that the feature isn't available in
this version, and works fully as a guest.

Every value goes in `G:\ETC-Music\local.properties` (never committed) or the environment, then REPLAY is built again
with `.\gradlew.bat :app:assembleArm64FossFast`.

## Status

| Integration | Status in the current build | Needs |
|---|---|---|
| ETC Account (username and password, recovery codes) | **Configured 14 Dec 2026.** Project `vlhmdthqjotjxopoarnv` ("Replay"), 6 migrations applied, 4 Edge Functions deployed; 72/72 live checks passed from the PC (`tools/etc/test_supabase_live.py`). Not yet tried from the app on a phone. | done |
| REPLAY Cloud sync, backup, restore and merge | **Configured.** The app's exact requests pass from the PC (upload, conflict, retry, restore, deletion, isolation). Not yet run by the app on a phone. | done |
| Kurox legacy profile (33 h 24 min) | **Waiting for ETC Labs.** Tables and functions are live. | the provisioning script, run once by ETC Labs (section 2) |
| Account deletion | **Configured.** Deployed and checked live (a deleted account can't sign in; its username frees up). | done |
| Discord status | **Configured, untested.** Application ID `1581739037344014497` in `local.properties`. A PC check suggests Public Client is on. Rich Presence hasn't been seen on a real Discord client. | redirect and Social SDK confirmed in the portal (section 3), then a phone test |
| Google Drive backup | **Probably blocked.** Google normally needs the app registered first. | An Android OAuth client for `com.etclabs.replay` |
| Discord logo picture | Optional | `ETC_DISCORD_ASSETS_BASE` |
| Website, source and community links | Optional (hidden until set) | `ETC_WEBSITE_URL`, `ETC_SOURCE_URL`, `ETC_COMMUNITY_URL` |
| In-app updates | Optional (off until set) | `ETC_UPDATE_REPO` |
| Public release signing | Needed before distributing | A release keystore |

## 1. ETC Account and REPLAY Cloud (Supabase, free tier)

ETC Account signs in with a **username and password**. Supabase Auth itself works with email addresses, so REPLAY's
account functions do the username part on the server:
- `account-register` creates the account. Without an email, it uses a private placeholder address no mail is sent
  to. It keeps the phone's REPLAY ID when it's free, and returns 8 one-time recovery codes.
- `account-login` turns the username into the account and signs in.
- `account-recover` sets a new password with a recovery code and ends every other session.

Passwords are hashed by Supabase Auth; recovery codes are stored only as bcrypt hashes. Tries are rate limited per
username: 10 failed logins in 15 minutes, 5 failed recoveries an hour. No Google or OAuth client is involved.

1. Create a project at <https://supabase.com> (the free plan is enough). Note its URL (`https://<ref>.supabase.co`)
   and **anon** key (Project Settings, API).
2. Authentication, Sign In / Providers: leave **Email** on; "Confirm email" can stay as it is (account-register
   marks REPLAY's accounts confirmed). Turn **off** "Allow new users to sign up": account-register still creates
   accounts with it off, and it closes Supabase's direct sign-up route.
3. Run the migrations, in order, with `supabase db push` or by pasting them into the SQL editor:
   - `supabase/migrations/20261212000000_etc_cloud.sql`;
   - `supabase/migrations/20261213000000_replay_legacy_profiles.sql`;
   - `supabase/migrations/20261214000000_etc_account.sql`;
   - `supabase/migrations/20261215000000_etc_account_hardening.sql` (column-level profile updates, server-only
     username and REPLAY ID, the REPLAY ID can't change);
   - `supabase/migrations/20261215000100_etc_service_role_grants.sql` (newer projects don't grant service_role on new
     objects automatically);
   - `supabase/migrations/20261215000200_etc_search_path.sql` (security advisor fix).
4. Deploy the functions (Supabase CLI, `supabase login` then `supabase link --project-ref <ref>`):
   ```
   supabase functions deploy account-register --use-api --no-verify-jwt
   supabase functions deploy account-login --use-api --no-verify-jwt
   supabase functions deploy account-recover --use-api --no-verify-jwt
   supabase functions deploy delete-account --use-api --no-verify-jwt
   ```
   `--use-api` bundles on Supabase's side (no Docker). `delete-account` checks the caller's token itself, so the
   gateway's legacy JWT check stays off for all four (`supabase/config.jsonc`), as Supabase recommends with the new keys.
   They read the service-role key from Supabase's own secrets; it is never in the app.
5. Add to `local.properties`:
   ```
   ETC_SUPABASE_URL=https://<ref>.supabase.co
   ETC_SUPABASE_ANON_KEY=<publishable key, sb_publishable_...>
   ```
6. Build. Settings, ETC Account then shows Create account, Sign in and the recovery-code flow.

Check it with a real round trip:
1. Create an account. Save the recovery codes, then sign out.
2. Sign back in, then try a wrong password: you should get "Wrong username or password".
3. Recover the account with one code; that code shouldn't work a second time.
4. Turn on REPLAY Cloud and sync. Check the rows in Supabase's table editor.
5. Sign in on a second phone. The library, username and REPLAY ID should come back.

**Done on 14 Dec 2026** for project `vlhmdthqjotjxopoarnv` with the Supabase CLI 3.6.0 (`G:\DevTools\supabase-cli`,
checksum verified), signed in by ETC Labs. `python -I tools/etc/test_supabase_live.py` runs 72 live checks with only
the publishable key and deletes its test accounts afterwards; the latest run passed 72/72
(`build-output/replay7-supabase-live-3.log`). The round trip above, in the app on a phone, is still to do.

## 2. Kurox legacy profile

Do this once the migrations from step 1.5 are in. The recovery code is typed at a prompt; only its bcrypt hash
reaches the database.

```
pip install bcrypt
set DATABASE_URL=<Supabase connection string>     (this shell only)
python supabase/provision/provision_legacy_profile.py --username Kurox --source-app "Mochy Music" ^
    --source-version 8.5.2 --listening 33h24m ^
    --evidence "Mochy Music 8.5.2 profile screenshot supplied to ETC Labs, total listening time 33 h 24 min"
```

Kurox then signs in and opens Settings, ETC Account, Restore a legacy profile. The details are in
[CLOUD.md](CLOUD.md#reserved-legacy-profiles-kurox).

## 3. Discord status (REPLAY's own Discord application)

REPLAY uses Discord's official OAuth2 sign-in with PKCE and the Social SDK presence scope (`sdk.social_layer_presence`).
It never uses a user token or a self-bot.

1. <https://discord.com/developers/applications>, New Application, named **REPLAY**. Set the REPLAY icon, which is
   `fastlane/metadata/android/en-US/images/icon.png` or `assets/discord/v1/replay.png`.
2. OAuth2: turn on **Public Client**, and add the redirect `discord-<APPLICATION_ID>:/authorize/callback`.
3. Turn on the **Social SDK** for the application, so the presence scope is allowed.
4. Add `DISCORD_CLIENT_ID=<APPLICATION_ID>` to `local.properties` and build. The manifest picks up the matching
   redirect scheme by itself.
5. Optional: host the repository's `assets/discord/v1/` pictures publicly and set `ETC_DISCORD_ASSETS_BASE` to that
   folder. Without it, Discord shows the application's own icon.

Check it on a phone with the Discord app signed in:
- In Settings, Integrations, Discord, log in. The status should read "Connected".
- Play a song. From a second Discord account, check that it shows "Listening to … on REPLAY".
- Then pause, skip and stop, and check the status follows each time.

Discord Social SDK 1.10+ can also set Android presence without signing in, over RPC to the installed Discord app.
That route needs Discord's SDK binary, downloaded with ETC Labs' developer account, plus a JNI bridge. It isn't
needed for the method above. See [DISCORD.md](DISCORD.md).

## 4. Google Drive backup

The FAST build now includes Google's Drive authorisation code, as the debug build always did. Google usually only
grants the Drive scope to an app registered with its package name and signing certificate.

- In Google Cloud Console, create an **Android** OAuth client for package `com.etclabs.replay`, using the SHA-1 of
  the key the APK is signed with.
- Turn on the Google Drive API.

The current test builds are signed with this PC's debug key:
- SHA-1 `DD:9E:C1:70:7D:03:AE:66:1F:35:74:65:89:2D:88:8C:5E:B8:68:C6`
- SHA-256 `5F:19:17:30:DA:61:A9:91:1A:C4:30:08:DD:DF:87:15:F4:75:65:40:96:5E:72:F1:85:16:52:9D:7C:54:07:8F`

A release key will have its own fingerprints, which also need adding. Local export and import (Settings, Storage)
need none of this.

## 5. Release signing (before any public release)

The FAST and debug APKs are signed with the local debug key and are for testing only. For a public release, create
a release keystore and set `STORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` as `app/build.gradle.kts` expects. Then
build the release type.

A release-signed REPLAY can't install over a debug-signed one. Testers should export their data, uninstall, install
the release and import.

## Never

- Never put the Supabase **service-role** key in `local.properties`, the app or git.
- Never put a recovery code in a file.
- Never use a Discord user token.

# REPLAY integration report

14 Dec 2026, phase 7. Supabase and Discord are configured.

| Integration | Implemented | Configured | Tested from the PC | Tested in the app on a phone |
|---|---|---|---|---|
| ETC Account (username and password) | yes | **yes**, live project | **72/72 live checks passed** | **not yet**: awaiting your test |
| REPLAY Cloud sync | yes | **yes** | **passed** (the app's exact requests) | **not yet** |
| Account and cloud deletion | yes | **yes** | **passed** | **not yet** |
| Kurox legacy profile | yes | tables and functions live | — | waiting for ETC Labs to run the provisioning script |
| Discord Rich Presence | yes (Mochy's code, REPLAY identity) | **yes**, Application ID in the build | configuration checks only | **not verified**: needs a real Discord client |
| Google Drive backup | yes | no Android OAuth client | — | — |

## Supabase project

- Project "Replay" (`vlhmdthqjotjxopoarnv`, ETC Labs organisation, region ap-southeast-1, Postgres 17).
- The app holds only the URL and the **publishable** key (`sb_publishable_…`), in git-ignored `local.properties`
  and compiled into the APK's BuildConfig.
- No secret key, service-role key or database password is in the source, the APK or this repository. The Edge
  Functions read the service role from Supabase's own environment.
- Set up with the Supabase CLI 3.6.0, signed in by ETC Labs (checksum verified).

### Migrations applied (6)

| Migration | What it does |
|---|---|
| `20261212000000_etc_cloud.sql` | cloud tables, forced RLS (each user sees only their own rows), sync RPCs |
| `20261213000000_replay_legacy_profiles.sql` | Kurox legacy profile tables (closed to the app) and claim functions |
| `20261214000000_etc_account.sql` | username, REPLAY ID, recovery-code hashes, attempt log, rate limit |
| `20261215000000_etc_account_hardening.sql` | **new.** The app may update only 4 harmless profile columns; the username and REPLAY ID come only from server-set metadata; the REPLAY ID can never change; reserved names are refused in the database itself |
| `20261215000100_etc_service_role_grants.sql` | **new.** Newer Supabase projects don't grant `service_role` on new objects, so the account functions were refused; explicit grants for `service_role` only |
| `20261215000200_etc_search_path.sql` | **new.** Security advisor fix |

### Edge Functions deployed (4)

`account-register`, `account-login`, `account-recover` and `delete-account`, bundled server-side (`--use-api`).

The gateway's JWT check is off for all four: the first three are public by design and rate limited inside, and
`delete-account` verifies the caller's token itself with `auth.getUser`.

### Defects found by testing against the real project, and fixed

1. **Accounts created without username or REPLAY ID.** Supabase Auth writes custom `app_metadata` after its insert,
   so the new-user trigger couldn't see it. `account-register` now writes them to the profile itself, as the
   service role, and undoes the account if the unique indexes reject them.
2. **Account functions refused by the database** (`permission denied for function etc_username_available`). Fixed
   with the `service_role` grants migration.
3. **Two security gaps** (found in review before deployment): a user could rewrite their REPLAY ID or username
   through the REST API, and Supabase's public sign-up endpoint could skip REPLAY's username checks. Both closed by
   the hardening migration.
4. **`legacy_profile_json` had a mutable search path**, flagged by Supabase's security advisor. Fixed.

### Live test results (`tools/etc/test_supabase_live.py`, log `build-output/replay7-supabase-live-3.log`)

72/72 passed against the real project, using only the publishable key, with the same requests the app sends. The
test accounts were deleted afterwards (0 users left).

| Area | What was checked |
|---|---|
| Anonymous access | can't read any REPLAY table (8 checked), can't call service-only functions; can ask whether a username is free |
| Registration | reserved, too-short and duplicate (any case) names refused; short passwords refused; 8 recovery codes; an 11-digit REPLAY ID; a taken REPLAY ID isn't reused |
| Profile | own username and REPLAY ID readable; REPLAY ID and username **can't** be changed through the API; the cloud-sync switch can |
| Login | right password works; case-insensitive username; a wrong password and an unknown user get the same answer; refresh token works |
| Cloud sync | liked songs, saved albums and artists, preferences, playlists with ordered songs, plays, device registration; summary counts match |
| Conflict and retry | an older playlist copy doesn't overwrite a newer one; the same play sent twice is stored once; an unlike is a tombstone |
| Restore | incremental pull and playlist songs come back in order |
| Isolation | a second user sees none of the first user's rows in 10 tables and views, and can't insert, update or delete them; the first user's data is intact afterwards |
| Cloud deletion | "delete my cloud data" empties every table for that user |
| Recovery | a code sets a new password; the same code fails the second time; the old password and old sessions stop working |
| Rate limit | after 10 wrong passwords the 11th try gets 429, even with the right password |
| Sign-out and account deletion | logout accepted; a deleted account can't sign in; its username is free again |

Supabase security advisor, after the fixes:
- 0 search-path warnings.
- 6 warnings that SECURITY DEFINER functions are callable by app roles. These are deliberate: each returns only the
  caller's own data (`auth.uid()`) or a narrow answer ("is this username free", "this legacy profile's status").
  None returns another user's data.

### Not tested from the PC

- The app's own UI flows on a phone, and offline queueing inside the app. The offline queue and retry logic run in
  the app (`etc/sync/`); the server side of retry is covered above.
- Restoring on a second real phone.

## Discord

- Application "Replay" (`1581739037344014497`) exists: Discord's public application endpoint answered 200.
  - Its name has a trailing space ("Replay "). You may want to rename it to REPLAY in the portal.
  - The activity name REPLAY shows is set by the app, not this field.
- `DISCORD_CLIENT_ID` is in `local.properties`, so the build includes it, along with the matching redirect scheme
  `discord-1581739037344014497` in the manifest.
- **Public Client: probably on.** A token request with a dummy code returned `invalid_grant` (code rejected), not
  `invalid_client`. That means Discord accepted the client without a secret.
- **The redirect URI and Social SDK enablement can't be seen from outside.** Please confirm in the portal:
  - OAuth2 → Redirects contains `discord-1581739037344014497:/authorize/callback`;
  - the Social SDK is enabled.

**Compared with Discord's documented Android method** (docs.discord.com, Social SDK, Mobile / Account Linking on
Mobile / Setting Rich Presence):
- **Matches:** the redirect format, mandatory PKCE, the `openid sdk.social_layer_presence` scopes, and no client
  secret in the app.
- **Differs:** Discord documents sending presence through the Social SDK library (`Client::UpdateRichPresence`).
  REPLAY (Mochy's code) opens its own gateway connection with the same OAuth token. It isn't a self-bot and uses no
  user token or bot token, but the docs don't cover this route, so a Discord change could break it.
- **Fallback, if that's needed or preferred:** the Social SDK Android library. It's downloaded from the Developer
  Portal with ETC Labs' account and wrapped through JNI.

Already in the code:
- song title, artist and artwork (via Discord external assets);
- updates on play, pause (the paused song stays up to 10 min, or clears at once with "clear on pause"), resume, skip
  and stop;
- reconnects with 1 s → 5 min backoff;
- the controls in Settings → Integrations → Discord.

**Rich Presence has not been verified with a real Discord client.**

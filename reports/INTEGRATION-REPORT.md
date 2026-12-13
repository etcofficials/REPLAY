# REPLAY integration report

13 Dec 2026, phase 6.

Every integration below is written and compiled into the APK. **None has been run against its real service**: ETC
Labs hasn't created the accounts they need yet. No credentials were invented. Until each one is set up, REPLAY says
plainly that it isn't available in this version and works fully without it. The setup steps are in
[docs/etc/CONFIGURATION.md](../docs/etc/CONFIGURATION.md).

## ETC Account (username and password)

You sign in with a **username and password only**. There's no Google sign-in, and REPLAY never asks for a Google
password.

| Part | Where |
|---|---|
| App: account client (register, sign in, refresh, recover, change password, sign out, delete) | `etc/account/EtcAccount.kt` |
| App: screens (create account, sign in, live username check, recovery codes, change password) | `etc/account/EtcAccountForms.kt`, `EtcAccountScreen.kt` |
| App: username rules (3–20 characters: letters, digits, `.` and `_`; no dot at either end or `..`; reserved names) | `etc/account/UsernameRules.kt` |
| Database: usernames, recovery-code hashes, attempt log, RLS, functions | `supabase/migrations/20261214000000_etc_account.sql` |
| Server: register, log in, recover | `supabase/functions/account-register`, `account-login`, `account-recover`, `_shared/account.ts` |
| Server: delete account | `supabase/functions/delete-account` |

**Security, as designed.**
- Passwords go only to Supabase Auth, which stores only a hash. REPLAY never stores them.
- Recovery codes are shown once and stored only as bcrypt hashes (pgcrypto). Each one works once.
- The service-role key lives only in Supabase's function secrets; the app has only the public anon key.
- Row Level Security is on for every table. The username, recovery-code and attempt tables can't be read or written
  by the app at all (`revoke all ... from anon, authenticated`). Each person can read only their own profile row.
- Rate limits per username: 10 failed logins in 15 minutes, 5 failed recoveries an hour.
- A recovery ends every other session (`etc_end_sessions`).
- A username can't be used to look up which account owns it: a wrong username and a wrong password get the same answer.
- The phone's **REPLAY ID** is kept when an account is created, if it's free. Signing in on another phone brings the
  account's REPLAY ID back.

**Checked off-device:**
- the Kotlin compiles;
- the username rules are unit tested;
- the app, the Edge Functions and the database constraint use the same rules and the same 19 reserved names (checked
  by reading all three);
- all 5 Edge Functions parse as TypeScript (Node's type stripping plus `--check`).

Results are in [TEST-REPORT.md](TEST-REPORT.md).

**Not checked:** a real round trip, which needs the Supabase project. Deno and the Supabase CLI aren't installed on
the build PC, so the functions haven't been executed.

## REPLAY Cloud (sync, backup, restore)

Unchanged from phase 5 apart from the account it belongs to. It works only once signed in to ETC Account, and needs
the same Supabase project.

## Discord status

REPLAY uses its **own** Discord application identity ("Listening to REPLAY"). The setup is in
[docs/etc/DISCORD.md](../docs/etc/DISCORD.md).

- **Sign-in:** OAuth 2.0 with PKCE on Discord's own page, scope `sdk.social_layer_presence`.
- **Never used:** self-bots, user-token extraction or hardcoded credentials. Older Mochy builds that read a web token
  have it wiped.
- **Transport:** a gateway connection authenticated with that OAuth token, the way the Discord Social SDK does it.
  When REPLAY's Discord application is registered, ETC Labs should confirm with Discord's developer terms that this
  use of the Social SDK scope is approved for the application.
- **Status now:** blocked; the page shows "Integration unavailable". It needs `DISCORD_CLIENT_ID` (in `local.properties`) from REPLAY's
  own Discord application.

## Google Drive backup

Code kept from phase 4. It probably needs an Android OAuth client for `com.etclabs.replay` registered by ETC Labs.

## What ETC Labs has to provide (all free tier)

1. A Supabase project: its URL and anon key in `local.properties`. Then three migrations, four functions, and
   "Confirm email" turned off.
2. A Discord application for REPLAY: its client ID in `local.properties`.
3. Optional: a Google Cloud Android OAuth client for Drive backup.
4. Optional: website, source and community links, an update repository, and a release keystore.
5. Once Supabase is up: run the Kurox provisioning script once, typing the recovery code at the prompt.

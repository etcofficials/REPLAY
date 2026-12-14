# Sign-in, registration and Discord fixes

14 Dec 2026. Source changes only. **No APK was built or replaced**, and nothing was published. `REPLAY-fast.apk` and
every backup are untouched.

## 1. Existing users had no way to sign in during setup

### Root cause
- **Setup never offered an account.** It went Welcome → Terms → "Create your profile", and that page only chose a
  *local* profile name.
- The account step (`Step.ReplayAccount`) had been taken out of setup on purpose. It jumped straight to the profile
  page, with a comment saying accounts live in Settings. So:
  - an existing user could never sign in from setup;
  - a new user picked a "username" that was never an account and had no password. That's the second report: the
    password had to be set later, in Settings.
- **`etcofficials` is on REPLAY's reserved list**, both in the app (`UsernameRules`) and on the server
  (`etc_reserved_usernames`), with `replay`, `admin` and others, to stop impersonation.
  - It isn't registered to anyone: the live project has **0 accounts and 0 legacy profiles**.
  - The old message, "That name is kept for REPLAY", was accurate but unhelpful.
- **The server couldn't tell the cases apart.** `etc_username_available()` answered only yes or no. Registering a
  reserved name came back as `username_taken`, so the app couldn't say "reserved" or offer "sign in instead".

### The new flow
- **Welcome page:** **Create account**, **I already have an account**, and **Use REPLAY without an account** (Local
  Mode). A build without REPLAY Cloud shows the single original button.
- **Every path then shows Terms**, accepted once on the device.
- **New user:**
  1. Create account: username, password, password again, Show/Hide.
  2. The username is checked live: rules, then the server says available, taken (with "It's mine: sign in instead")
     or reserved.
  3. Registration sends the username and password together. No account exists until both are accepted.
  4. Recovery codes (shown once, with Copy).
  5. Profile photo. The username is fixed at this point, and the card shows the account's REPLAY ID and join date.
  6. The REPLAY ID card, then Home.
- **Existing user:**
  1. Sign in: username, password, Show/Hide, Forgot password, Create account.
  2. On success, the account's username, REPLAY ID and join date become the phone's, and the card shows them.
  3. Home.
  4. If REPLAY Cloud already holds the account's library or settings, sync turns on and brings them back. This is
     the merge that never deletes. The phone's own photo, name, ID and join date are protected from the settings
     restore.
  5. Profile creation is skipped.
- **Forgot password:** username, recovery code, new password twice.
- **Never a second identity.** If setup is reopened while signed in, or the app closed after the account was made,
  setup carries on with that account. The profile and codes pages can't go back to "create" once the account exists.
  Sign-in never creates an account; a failure changes nothing.
- **Local Mode** is the previous behaviour. A name that an account already has offers "sign in instead".

### Messages, now kept apart
| Case | Message |
|---|---|
| reserved | "That name is reserved for REPLAY and ETC Labs. Choose another." |
| taken | "That username already has a REPLAY account. If it's yours, sign in instead." (with a sign-in link) |
| invalid | The specific rule: too short, too long, characters, or full stops |
| wrong password, or unknown user | "Wrong username or password." The same answer for both, so it gives nothing away |
| no connection | "Couldn't reach REPLAY Cloud. Check your connection and try again." |
| too many tries | "Too many tries. Wait a while and try again." |

## 2. Password at registration

- **Collected before registering.** The Create account page requires the password and a matching confirmation.
- **Policy (the provider's own, nothing arbitrary):**
  - 8 to 128 characters, enforced in the app and in `account-register` / `account-recover`;
  - **new:** no space at the start or end, in the app and on the server (`password_edge_spaces`). A space inside is
    fine;
  - an empty or missing password is refused.
- **Handling:**
  - the password goes over HTTPS to the account function, and Supabase Auth stores only its hash;
  - it's never kept in a profile table, preferences, the local database or logs;
  - error messages never contain it (checked by a live test);
  - the session is sealed with the keystore-backed SecretVault.
- **Username sign-in:**
  - Supabase Auth signs in by email, so `account-login` turns the username into the account's sign-in address on the
    server, with the service role;
  - no client ever sees another user's email;
  - an unknown username and a wrong password get the same answer;
  - attempts are rate-limited (10 failures per username per 15 minutes).
- **Existing accounts:** there are none (0 users, 0 without a password), so nothing needed migrating or resetting.

## 3. Discord "Invalid OAuth2 redirect_uri"

| | |
|---|---|
| redirect_uri REPLAY sends | `discord-1581739037344014497:/authorize/callback` (from `DiscordAuth.RedirectUri`; the token exchange sends the same) |
| What should be registered in Discord | the same string, character for character |
| Root cause | **That URI isn't saved in the application's OAuth2 Redirects list.** It was listed as a step for ETC Labs in the earlier reports and hasn't been done. Discord shows "Invalid OAuth2 redirect_uri" exactly when the sent URI isn't registered. |

- **Rest of the flow (no changes needed):**
  - authorize URL: `https://discord.com/oauth2/authorize` with client_id `1581739037344014497`, `response_type=code`,
    scope `openid identify sdk.social_layer_presence`, state, and PKCE S256;
  - no client secret in the app;
  - the callback activity's filter matches the `discord-1581739037344014497` scheme (checked in the built APK);
  - state is checked in constant time and expires after 15 minutes; the verifier is held for one attempt;
  - tokens, state and verifier are sealed on disk (`SecretPreferences`) and kept out of backups;
  - access-denied, expiry and network errors have their own messages;
  - the callback never touches ETC Account.
- **Public Client is on.** Discord's token endpoint accepted a secret-less request and only rejected the deliberately
  fake code.
- **Changed:** a state mismatch used to always say "expired". It now says whether it expired or didn't match, and
  logs only the shape of the redirect, never its code or state.
- **Not tested:** the full flow needs your Discord login in a browser, so it hasn't been tested end to end.

### What you need to do in the Discord Developer Portal
1. Open the REPLAY application, then **OAuth2**.
2. Under **Redirects**, click **Add Redirect** and enter exactly `discord-1581739037344014497:/authorize/callback`.
   Then click **Save Changes**.
3. On the same page, leave **Public Client** on.
4. The scope `sdk.social_layer_presence` needs the **Social SDK** enabled for the app (Discord Social SDK →
   Getting Started). If it isn't, Discord will say "Invalid scope" next.

The installed APK already sends this exact URI, so linking should work after step 2 with no new build.

## 4. Discord "That sign-in link had expired" (after the redirect was registered)

### Root cause (from the code; not yet confirmed with a phone log)
- **Coming back to the Discord page ended the sign-in.** `DiscordScreen` waits 1.5 s after the page resumes, then
  calls `DiscordAuth.cancelWaiting()`. If the login still looked "in browser", that **deleted the saved state and
  PKCE verifier**.
- **That happens on many normal paths:**
  - REPLAY comes to the front while Discord's page is still open (from the recents list, or a browser ↔ Discord app
    hand-off);
  - the Discord app or browser hands the callback over more than a moment after REPLAY is back in front.
- **Then the callback found no transaction**, and the old code showed one message for every state failure:
  "That sign-in link had expired". So the toast matched a missing transaction, not a real expiry.
- **Ruled out** by reading the code:
  - the timestamps are `System.currentTimeMillis()` on both sides, in milliseconds, with no seconds/UTC mix-up;
  - the 15-minute comparison is right;
  - the state is saved before the browser opens, sealed in the settings store, so it survives process death;
  - nothing else handles the `discord-1581739037344014497` scheme.
- **Also fragile:** only one transaction was kept. Tapping Link twice, or an older Discord page still open, replaced
  the state, so the earlier page's callback could never match.

### Fix
- **`DiscordOAuthTransactions`** (new, plain Kotlin, unit-tested):
  - each sign-in is its own transaction (state, verifier, start time), stored sealed as a small list;
  - the newest 3 are kept, each for 15 minutes;
  - a transaction ends only when its callback is handled or it expires, **never on resume**;
  - finished states are remembered as hashes, so a repeated callback is a quiet duplicate, not an error;
  - a transaction saved by the old build (`millis|state` plus the separate verifier key) is still read.
- **`DiscordAuth.finish`:**
  - classifies every callback as accepted, denied, duplicate, transaction missing, expired, state mismatch, verifier
    missing or malformed;
  - each has its own message, and the token exchange failing and network errors have their own;
  - only the category is logged, never the code, state, verifier or tokens;
  - callbacks are handled one at a time (a mutex);
  - the verifier is kept until the token exchange finishes; the transaction then ends either way, since a code works
    only once.
- **`cancelWaiting()`** now only puts the button back.
- **`DiscordLoginActivity`:** a recreated activity (configuration change) doesn't handle its intent a second time.
- **The completed-state list** is excluded from backups, like the other Discord keys.

### Tests
`DiscordOAuthTransactionsTest` (13 unit tests) covers:
- persistence and reading back (process recreation);
- exact state comparison;
- expiry at 15 minutes, in milliseconds, with a clock moved back not counting as expiry;
- a missing transaction, a missing verifier, malformed callbacks, a denial;
- duplicates, also after process recreation;
- starting again with an older page still open; pruning;
- the reported case (REPLAY back in front before the callback);
- the older build's saved format;
- reading a successful token reply.

**Not reproduced:** I couldn't reproduce the failure on a phone, and the full Discord sign-in still hasn't been tested
end to end. The next phone test will show which category fires, if any.

### Known, not changed
`backup/CloudSignIn.kt` (Dropbox and OneDrive backup sign-in, inherited from Mochy) has the same "delete on resume"
pattern and could fail the same way.

## 5. Discord "invalid_scope" (after the redirect was registered)

### What REPLAY sends (`DiscordOAuthRequest.authorizeUrl`, unit-tested)
`https://discord.com/oauth2/authorize?client_id=1581739037344014497&response_type=code&redirect_uri=discord-1581739037344014497%3A%2Fauthorize%2Fcallback&scope=openid%20sdk.social_layer_presence%20identify&state=…&code_challenge=…&code_challenge_method=S256`

### Root cause
- **The redirect URI works now.** Discord sent `error=invalid_scope` back to REPLAY's own callback, which it does
  only for a registered redirect.
- **`openid` was already being sent.** The earlier build sent `openid identify sdk.social_layer_presence`.
  - `openid` and `identify` are standard scopes that any application may request.
  - `sdk.social_layer_presence` is granted only to an application that **has the Discord Social SDK enabled**.
- **So the refused scope is `sdk.social_layer_presence`**, and the fix is in Discord's Developer Portal, not in the
  scope string.
- **Not confirmed from Discord's side:** Discord's public application information shows no Social SDK flag, so this
  can't be read from the PC. The error's meaning, and that the other two scopes are always allowed, are what point
  here.

### What to do in the Developer Portal (REPLAY app, ID 1581739037344014497)
1. Open **Discord Social SDK** in the left menu, then **Getting Started**.
2. Fill in the short form and submit it. This enables the Social SDK for the application.
3. On the same page or the **OAuth2** page, check the Social SDK settings are saved.
4. Leave **OAuth2 → Public Client** on.
5. Leave the redirect `discord-1581739037344014497:/authorize/callback` as it is.

Then tap **Link Discord Account** again. No new APK is needed for this step.

### Code changes
- **The authorize URL is built by `DiscordOAuthRequest`**, plain Kotlin and unit-tested:
  - scopes are Discord's documented default for Social SDK presence (`openid sdk.social_layer_presence`) plus
    `identify`, which `/users/@me` needs for the name and picture;
  - spaces are encoded as `%20`, the redirect exactly as registered;
  - the PKCE S256 challenge is checked against RFC 7636's own example.
- **Discord's errors have their own categories (`DiscordOAuthError`)**, each with a message that says what to do:
  - access denied;
  - **invalid scope** (says the Social SDK must be on);
  - invalid redirect, invalid request;
  - unauthorized client (Public Client off), invalid grant;
  - server error.
  - The same applies to token-exchange errors.
- **A link no longer fails over the profile.** It's made once the tokens are kept. If the name and picture can't be
  read just then, they're fetched again when the Discord page opens.
- **The log records only the request's scopes and redirect**, never state, verifier, code or token.

### Tests
`DiscordOAuthTransactionsTest`: 18 tests. The 5 new ones cover:
- scope construction, with `openid` present and no duplicates;
- `%20` encoding;
- redirect preservation, client ID and response type;
- PKCE S256 with the verifier never sent;
- error categories, with an `invalid_scope` callback classed as a denial.

### Still needs a real test
- Linking with your Discord account on the phone, after the Social SDK is enabled.
- Rich Presence appearing on your Discord profile while music plays, and clearing on pause or stop.
- Disconnecting, restarting the app with the link kept, and cancelling.

## 6. Rich Presence through the Discord app (Social SDK 1.10+, no sign-in)

### What Discord's documentation says
From the pages on docs.discord.com: setting-rich-presence, mobile, using-c++, account-linking-on-mobile.
- **Android works without authentication:** "Rich Presence via RPC … is supported on desktop, and on Android (from
  Social SDK 1.10+)". "Rich Presence can be set without authentication." It goes "directly … through RPC" to the
  Discord app: no OAuth, no account linking.
- **The Discord app is required:** "on Android — the Discord app must be installed and signed in". There's no
  presence on phones without it.
- **Three calls:** `Client::SetApplicationId`, build an `Activity`, `Client::UpdateRichPresence` (no `Connect()`).
- **Fields:**
  - type (Listening is allowed; Discord recommends Playing for games);
  - name, details, state, details URL;
  - large and small image as **external https URLs** (1024×1024 recommended);
  - start and end timestamps **in seconds**;
  - up to 2 buttons.
- **Getting the SDK:** "Fill out the form … Click Submit and the Social SDK will be enabled for your application.
  Once enabled, you'll find binaries for the Social SDK under Downloads." **So the Getting Started form is still
  required.** It only unlocks the binaries; no approval wait is described.
- **What it is:** a native library (`discord_partner_sdk.aar`, used from C++ through Prefab), with one Java setup call
  (`DiscordSocialSdkInit.setEngineActivity`). No plain Kotlin API is documented.

### What's implemented (switched on when the SDK file is present)
- **`discord/SocialSdkPresence.kt`:**
  - loads the bridge;
  - checks the Discord app is installed (manifest `<queries>` for `com.discord`);
  - makes the setup call from `MainActivity`;
  - runs all native work on one dedicated thread;
  - pumps the SDK's callbacks only while a presence is up (every second) or a call is waiting (every quarter
    second), and for two seconds after a clear. **Nothing runs when nothing is playing.**
- **`app/src/main/cpp/discord/replay_discord.cpp`** (JNI, C++20): `SetApplicationId`, then an `Activity` with type,
  name, details, details URL, state, large and small image URLs and texts, start and end seconds, then
  `UpdateRichPresence` with a result callback, `ClearRichPresence` and `RunCallbacks`.
- **`DiscordPresence`** routes each update:
  - through the Discord app when it can (SDK in the build, app installed);
  - through the signed-in route if Discord refused that one and the person is signed in.
  - Everything the existing pipeline does carries over:
    - song and artist (with the privacy switches);
    - cover, or REPLAY's logo, as an https URL;
    - timestamps;
    - updates on track change, seek, pause and resume;
    - a paused song kept briefly, then cleared;
    - clearing on stop or when switched off;
    - Discord's update rate limit.
- **Discord settings page:** the switch works without signing in when the app route is available.
- **Build wiring:** `app/build.gradle.kts` and `CMakeLists.txt` switch everything on only when
  `third_party/discord_social_sdk/discord_partner_sdk.aar` exists, which also sets `BuildConfig.DISCORD_SOCIAL_SDK`.
  The `.aar` is git-ignored.
- **The existing sign-in (OAuth) stays** as the other route.

### Not verified (and why)
- **The bridge hasn't been compiled yet.** It's written against the calls in Discord's documentation, but the SDK's
  header (`discordpp.h`) only comes with the download. Any difference in names is fixed when the SDK arrives.
- **Builds without the SDK** compile and behave as before: the route reports unavailable.
- **Needs a phone:** presence appearing (Discord app installed and signed in, music playing, pause, resume, stop).
- **Licence:** REPLAY is GPL-3.0 and the SDK is closed. Read Discord's SDK terms at download; bundling may need the
  copyright holders' permission.
- **Art Assets and the Rich Presence Visualizer** (Developer Portal) were noted as references. The Visualizer is only
  a preview. REPLAY sends the cover as an external URL, so no uploaded assets are needed.

## Supabase changes (applied to the live project)
- **Migration `20261217000000_etc_username_status.sql`:** `etc_username_status(name)` returns `invalid`, `reserved`,
  `taken` or `available`. It's executable by anon, authenticated and service_role, with `search_path` fixed.
- **`account-register`:** uses it, and refuses reserved names as `username_reserved` (409).
- **`account-login`:** also returns the profile's `joined_on`, so a phone signing in restores the join date.
- **`_shared/account.ts`:** passwords with a space at either end are refused (register and recover).
- RLS is unchanged. Profiles stay readable only by their owner, as checked by the live tests.

## Tests
- `tools/etc/test_auth_flow_live.py` against the live project: **42/42**
  (`build-output/replay9-auth-live-2.log`). It covers:
  - the reserved, taken, invalid and available cases;
  - registration with username and password; empty, short, edge-space and missing passwords;
  - duplicate registration in any letter case; reserved-name registration;
  - sign-in returning the same user, REPLAY ID and join date, with the profile unchanged;
  - wrong password, and an unknown user given the same answer; a failed sign-in creating nothing;
  - session refresh (persistence) and sign-out revoking it;
  - recovery codes, a used code refused, and the old password refused;
  - RLS and cleanup.
- `tools/etc/test_supabase_live.py` (the earlier account and cloud suite): **72/72**
  (`build-output/replay9-supabase-live-1.log`).
- Android compile with these changes: `build-output/replay9-compile-1.log`, BUILD SUCCESSFUL, no errors.
- Unit tests: see below.
- **Not tested:** the setup screens on a phone. No phone is authorised, so they've only been compiled.

## Remaining
- **Decide about `etcofficials`.** It's reserved for everyone, ETC Labs included. If ETC Labs wants it as its own
  account, I can take it off the reserved list just long enough for you to register it. Registered, it's then taken
  and protected in the same way.
- **Email recovery isn't available.** Accounts are username-only with private placeholder addresses, and the project
  has no mail sender (SMTP) set up. Recovery uses one-time recovery codes. Email recovery would need an SMTP provider
  in Supabase, an optional verified email at sign-up, and a password-reset link handled by the app.
- **Profile pictures aren't stored in REPLAY Cloud** (there's no upload), so signing in on a new phone can't bring one
  back.
- **Supabase dashboard:** turn off "Allow new users to sign up" for email (Authentication → Providers → Email), so
  accounts come only through `account-register`.

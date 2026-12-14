# Mochy Discord status: how it works, and why REPLAY gets invalid_scope

14 Dec 2026. Read-only research. No code was changed and no APK was built.

**Source read:** upstream Mochy, `realidkroo/Mochy-Music`, fetched as the git remote `upstream`. The newest commit is
`ba940bbd` (13 Dec 2026, tag `mochy-10.2.2`). Every claim below comes from that code, its git history, or the Discord
docs pages listed at the end.

## Summary

- **Mochy and REPLAY use the same mechanism.** REPLAY is a fork of Mochy and already contains Mochy's current Discord
  code. The gateway connection is byte-for-byte the same, except that the `browser` field says "REPLAY" instead of
  "Mochy".
- **Both apps request the same scopes:** `openid`, `identify`, `sdk.social_layer_presence`.
- **The only difference is the Discord application each build uses.** Mochy's builds use Mochy's own Discord
  application, whose ID comes from the GitHub secret `DISCORD_CLIENT_ID`. REPLAY uses the REPLAY application.
- **Why REPLAY gets invalid_scope:** Discord rejects the scope on its authorise page for REPLAY's application. That
  page sees only the client ID, scopes and redirect, and the code sends the same scopes as Mochy. The only remaining
  difference is the application's setup on Discord's side: the Social SDK has not been turned on for the REPLAY
  application.
- **No code change in REPLAY can fix that.** Discord's docs say how to turn it on: Developer Portal → Discord Social
  SDK → **Getting Started**, fill in the form, Submit, "and the Social SDK will be enabled for your application".
- **One caveat:** none of the docs pages I read say in so many words that `sdk.social_layer_presence` fails until that
  form is submitted. That conclusion comes from elimination (identical code and scopes, different application), and
  from Mochy's own code comment quoted in section 3.

## 1. The original source files, commits and PRs

**Mochy's current Discord code** is all under `app/src/main/kotlin/com/mochyy/mochymusic/discord/`:

| File | Role |
|---|---|
| `DiscordAuth.kt` (311 lines) | OAuth2 sign-in: authorisation code with PKCE, a public client, no secret. Exchanges the code for a token, renews it, revokes it, and wipes the login tokens that older builds stored. |
| `DiscordLoginActivity.kt` | Receives the browser redirect `discord-<clientId>:/authorize/callback`. |
| `DiscordHttp.kt` | An OkHttp client for `https://discord.com/api/v10` (token, revoke, profile, asset registration). |
| `DiscordGateway.kt` (192 lines) | A WebSocket to `wss://gateway.discord.gg/?v=9&encoding=json`. Sends IDENTIFY with `"Bearer <oauth token>"`, keeps the heartbeat going, and sends PRESENCE_UPDATE (op 3). |
| `DiscordPresence.kt` | Follows playback and settings, decides when to send, and connects or reconnects with backoff. Renews the token when Discord closes the connection with 4004. |
| `PresenceActivity.kt` | Builds the activity: type, name, details, state, timestamps, assets and buttons. |
| `PresenceSettings.kt`, `PresenceText.kt`, `PresenceImages.kt`, `PictureHosts.kt`, `UploadedPictures.kt` | Settings, text templates, and getting artwork onto Discord as external assets. |
| `SpinningArtwork.kt`, `CanvasGif*.kt`, `GifEncoder.kt` | Optional animated artwork. |

**Wiring outside that folder:**
- `di/DiscordEntryPoint.kt` (dependency injection).
- `viewmodels/DiscordViewModel.kt` and `ui/screens/settings/integrations/discord/*` (the Settings page).
- `playback/MusicService.kt` (`discordPresence.update(NowPlaying(...))` around line 4390, `nudge()` around 1287, and
  `update(null)` around 5219).
- `app/build.gradle.kts` lines 128–132: `DISCORD_CLIENT_ID` comes from `local.properties` or the environment and
  becomes a BuildConfig field. The manifest placeholder becomes the scheme `discord-<id>`.
- `.github/workflows/build.yml:58`, `build_pr.yml:56` and `release.yml:102/121` inject
  `secrets.DISCORD_CLIENT_ID`.

**History:**
- **PR #302** ("feat: show spotify canvas in discord rpc"), by `hikayra`, merged 19 Nov 2026 as merge commit
  `f155a489`. It adds the Spotify-canvas animated artwork to an existing status: CanvasGif*, PresenceImages,
  SpinningArtwork, settings UI and storage. **It did not create the Discord status or change how it connects.**
- **`907f770a`** (21 Oct 2026): the first commit containing `gateway.discord.gg` and `sdk.social_layer_presence`.
  This is the current OAuth plus gateway mechanism.
- **`692b8340` (27 Oct 2026, "goodbye to musicfy say hellow to mochy music") and later** carry the same scopes.
  `922d11a1` (23 Nov) hardened HTTP and secrets. `3be1bfe4` (5 Dec) rewrote comments.
- **The older mechanism, before October 2026, was a user token, which is not allowed for REPLAY:**
  - Commit `1561aab4` (18 Jun 2026) has `utils/DiscordRPC.kt`, which imports `com.my.kizzy.rpc.KizzyRPC` and takes a
    `token: String`. `app/build.gradle.kts` includes `implementation(project(":providers:kizzy"))`.
  - The leftover string `discord_information` (still in `values/strings.xml`, line 409, and no longer used by any
    code) says: *"mochy uses the KizzyRPC library … using the Discord Gateway connection, which may be considered a
    violation of Discord's TOS … mochy will only extract your token"*.
  - The current `DiscordAuth.kt` deletes those old keys: *"older mochy builds logged in by reading the account's own
    login token out of a web page … wiped"*.
- **The "Discord RPC" provider named in `.github/CONTRIBUTING.md:12` is out of date.** Current upstream has only
  `providers/lastfm` and `providers/shazamkit`. The Kizzy provider is gone.

## 2. How the status actually gets from the phone to Discord

1. **Settings → Discord → Sign in.** `DiscordAuth.loginUri()` opens `https://discord.com/oauth2/authorize` in the
   browser with:
   - `client_id`;
   - `response_type=code`;
   - `redirect_uri=discord-<id>:/authorize/callback`;
   - `scope=openid identify sdk.social_layer_presence`;
   - `state`;
   - `code_challenge` (S256).
2. **Back from the browser.** Discord redirects to the app's custom scheme, and `DiscordLoginActivity` passes it to
   `DiscordAuth.finish()`. That checks `state`, then POSTs `/oauth2/token` with the code, the verifier, `client_id`
   and the redirect. There is **no client secret**: it's a public client. The access and refresh tokens are stored
   locally in DataStore.
3. **Playback.** `MusicService` calls `DiscordPresence.update(NowPlaying(...))` on track change, play/pause and seek,
   `nudge()` when the connection returns, and `update(null)` on stop.
4. **Sending.** `DiscordPresence` combines the signed-in state, the settings (settled for a moment so typing doesn't
   send a status per letter) and the current track. It then:
   - opens one `DiscordGateway`, sends **IDENTIFY with `"token": "Bearer <OAuth access token>"`** (plus capabilities
     and intents "what the social sdk sends"), and waits for READY;
   - sends **op 3 PRESENCE_UPDATE** with the activity;
   - registers artwork through the REST API with the same Bearer token, as external assets.
5. **Lifecycle.**
   - Discord drops the status when the socket closes, so a killed app doesn't leave an old song showing.
   - On close, it reconnects with backoff. A 4004 close renews the token.
   - Signing out revokes both tokens at `/oauth2/token/revoke`.

**What runs on the phone:** only Mochy's own Kotlin code, with OkHttp for HTTPS and the WebSocket. There is **no
Discord SDK, no Discord binary and no native library**. There are no Discord-specific permissions; it uses the normal
`INTERNET` permission.

## 3. Requirements

| Question | Answer, from the code |
|---|---|
| Discord's Android app installed? | **No.** The connection goes straight to `gateway.discord.gg`. The Discord app is only used, optionally, to open the sign-in page. |
| Discord account sign-in? | **Yes.** OAuth2 in the browser. Presence is sent as that account. |
| Is a client ID enough? | **In code, yes**: PKCE public client, no secret. **On Discord's side, the application must accept the `sdk.social_layer_presence` scope.** Mochy's own comment says: *"the social layer presence scope is discord's own bundle … any app can turn it on in the developer portal unlike the activities write scope on its own which needs discord's approval"* (`DiscordAuth.kt`, companion). Discord's docs give the portal step: Discord Social SDK → Getting Started → fill in the form → Submit. |
| A backend or server? | **No.** Everything happens on the phone. |
| Deprecated or unsupported APIs? | OAuth2 with PKCE and the REST token, revoke and user endpoints are documented. **Sending presence over the gateway with an OAuth Bearer token is not documented** on the Discord pages I read. They show presence only through the Social SDK (`UpdateToken(Bearer)` → `Connect()` → `UpdateRichPresence()`). Mochy copies what the SDK sends (its comment: *"signed in with the oauth token the way discord's own social sdk does it"*). The gateway URL uses `v=9`. |

## 4. Dependencies and configuration

- **Libraries:** OkHttp (HTTP and WebSocket), kotlinx.serialization, DataStore, Hilt. There is no Discord library.
- **Configuration:**
  - `DISCORD_CLIENT_ID` in `local.properties`, or the environment (CI secret).
  - The redirect `discord-<id>:/authorize/callback` registered on the Discord application.
  - **Public Client** turned on.
  - The **Social SDK turned on** for the application.
- **Permissions:** `INTERNET`. The `<queries>` entries only help find a browser.

## 5. Side by side: Mochy (upstream) and REPLAY

| Part | Mochy `upstream/main` | REPLAY (etc-music plus the uncommitted work) |
|---|---|---|
| Sign-in | `DiscordAuth.loginUri()`, PKCE, scopes `openid identify sdk.social_layer_presence` | Same flow, moved into `DiscordOAuthTransactions.kt` (`DiscordOAuthRequest`). Same three scopes (order `openid sdk.social_layer_presence identify`), %20 encoding. Each attempt has its own transaction (this fixed "link expired"), and errors are sorted into types. |
| Redirect | `discord-<id>:/authorize/callback` | Identical (`DiscordOAuthRequest.redirectUri`). |
| Token exchange and renewal | `/oauth2/token`, no secret | Identical. A profile fetch that fails no longer fails the sign-in. |
| Gateway | `DiscordGateway.kt` | **Identical**: one line differs (`"browser": "REPLAY"`). |
| Presence logic | `DiscordPresence.kt` | Same, plus the uncommitted `SocialSdkPresence` route, which does nothing without the AAR. |
| Activity layout | Mochy's defaults | REPLAY: Listening, details = title, state = artist, large = artwork, small = REPLAY logo, real timestamps. |
| Playback hooks | `MusicService` update, nudge and update(null) | Identical (lines 1295, 4389–4403, 5223). |
| Client ID | Mochy's application (GitHub secret) | REPLAY's application (set in `local.properties`; value not shown) |
| Result | Works (per Mochy's README and its users) | `invalid_scope` on Discord's authorise page |

**Why Mochy works and REPLAY doesn't:** Discord returns `invalid_scope` on the authorise page, before any REPLAY code
runs past building the URL. At that point Discord has only the client ID, the scopes and the redirect. The scopes are
the same set Mochy sends and the redirect is accepted, so the client ID's application settings are the difference.
Mochy's application has the presence scope available; REPLAY's doesn't yet.

## 6. Can REPLAY adapt it, legally and technically?

**Licence.** Both apps are GPL-3.0. REPLAY is a declared fork and already keeps Mochy's attribution in its file headers
and README. Using Mochy's code needs nothing more than keeping that. No code has to be copied anyway: it's already in
REPLAY.

**Technically.** Yes, and it's already built. Once Discord accepts `sdk.social_layer_presence` for the REPLAY
application, the existing sign-in, gateway and presence code is the same code Mochy runs, so it should work. That
still has to be confirmed on a real phone, following the rule never to claim Rich Presence works without a device
test.

**Policy: you need to decide this.**
- The token is a proper OAuth token. You approve it on Discord's page, it is limited to the presence scopes, and you
  can revoke it. It is **not** a user token or a self-bot.
- But **sending presence over the gateway with that token is not a documented public API.** It copies what the closed
  Social SDK does. That is close to your rule "no unofficial private APIs".
- The documented alternative is the Social SDK itself (the AAR). That is a closed binary, and including it raises the
  GPL question already noted.
- Both routes need the Social SDK turned on for the REPLAY application first.
- **Eligibility is unclear.** The form asks for "details about your game", and the pages I read don't say whether
  non-game apps qualify.

## 7. Plan

**Step 1 (you; not done on your behalf):** in the Developer Portal, open the REPLAY application → Discord Social SDK →
Getting Started. Fill in the form truthfully: REPLAY is a music player, not a game. If eligibility is unclear, ask
Discord first.

**Step 2 (only after Step 1 succeeds):** I check the sign-in on the real authorise page. A test of the URL alone
should show the consent screen instead of `invalid_scope`.

**Step 3: no new mechanism.** Keep REPLAY's current OAuth (with the fixes) and the Mochy gateway path as the Android
route. Then:
- Keep the REPLAY layout: Listening, title, artist, artwork, REPLAY logo, real timestamps.
- Keep the play, pause, resume, seek, track change and stop updates, which come from the existing MusicService hooks.
- Decide what to do with the uncommitted `SocialSdkPresence` and JNI bridge. They do nothing without the AAR. I'd
  recommend removing them unless you choose the official SDK route, but not without your go-ahead.

**Step 4:** test on the older test phone (not the A36), and only once you confirm it's connected and authorised. Check:
- sign-in;
- status appears;
- pause and resume;
- seek moves the timestamps;
- next track;
- stop clears it;
- closing the app clears it;
- signing out revokes the tokens.

**Windows** stays separate: desktop IPC RPC, no change.

**If Discord won't turn on the Social SDK for a non-game app,** there is no supported Android route. The status stays
unavailable, and REPLAY must not go back to the Kizzy or user-token method that Mochy used before October 2026.

## Sources

- Mochy repository `realidkroo/Mochy-Music`, at `upstream/main` `ba940bbd` and commits `907f770a`, `692b8340`,
  `922d11a1`, `3be1bfe4`, `1561aab4`.
- PR #302: https://github.com/realidkroo/Mochy-Music/pull/302
- Discord docs:
  - Social SDK Getting Started (C++ guide, "Enable Discord Social SDK for Your App"):
    https://docs.discord.com/developers/discord-social-sdk/getting-started/using-c++.md
  - OAuth2 scopes: https://docs.discord.com/developers/discord-social-sdk/core-concepts/oauth2-scopes
  - Overview: https://docs.discord.com/developers/discord-social-sdk/overview.md

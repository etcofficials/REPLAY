# Discord status (Rich Presence) in REPLAY

REPLAY keeps Mochy's Discord integration as it was built and changes only its identity, plus a set of privacy
switches. Friends see **Listening to REPLAY** (or the line you set), the song, the artist, artwork, a progress bar
and up to two buttons.

## How Mochy's integration works (kept)

Code: `app/src/main/kotlin/com/mochyy/mochymusic/discord/`, settings page
`ui/screens/settings/integrations/discord/`.

- **Sign-in:** OAuth 2.0 with PKCE on Discord's own page in the browser (`DiscordAuth.kt`), redirect
  `discord-<client id>:/authorize/callback`, scope `sdk.social_layer_presence`. No client secret ships, the password
  never passes through the app, and the app never reads or stores the user's Discord **account token**. Older Mochy
  builds that did read a token out of a web page have that token wiped (`forgetOldLogin`).
- **Transport:** one Discord gateway connection authenticated with that OAuth token (`DiscordGateway.kt`), the way
  the Discord Social SDK does it. The status lives only as long as the connection, so if the app is killed Discord
  clears it on its own and an old song never stays up.
- **Source of truth:** the player itself. `NowPlaying` is filled from the media session (title, artist, album,
  artwork, position, duration, speed, playing/paused, YouTube id); nothing is guessed.
- **Updates:** on song change, pause, resume, seek and skip; cleared when nothing is playing, when the queue ends, on
  pause after a short hold (immediately with *Clear on pause*), in offline mode, and when the switch is turned off.
- **Rate limits:** an update is only sent when something people can see would change (the moving times don't count,
  only a jump like a seek), never more often than the refresh interval (1–10 s, default 3 s), and reconnects back off
  1 s → 5 min. A network check skips connecting when offline.
- **Pictures:** Discord only shows web pictures, so artwork URLs are registered through
  `/applications/<id>/external-assets`; rotating artwork, Spotify Canvas and Apple animated covers are rendered to GIFs
  and put on a free host first (that's explained on the page).
- **Buttons:** YouTube Music (the exact song page when the song came from YouTube, otherwise a search), Spotify,
  Apple Music, Tidal searches, and *Open REPLAY*.

### Compared with the official Discord Social SDK

Discord's Social SDK documents two ways to show presence. Mochy's method uses the Social SDK's own presence scope
(`openid sdk.social_layer_presence`, which is what `Client::GetDefaultPresenceScopes` asks for) and account linking,
which Discord's mobile guide lists as what presence needs on mobile. Social SDK 1.10+ can also talk over RPC to the
Discord app installed on an Android phone. That path needs Discord's closed-source SDK binary, downloaded from the
developer portal under Discord's own terms, which can't be committed to a GPL-3.0 repository, so REPLAY keeps
Mochy's method. It is not a self-bot and uses no user token.

Re-checked 13 Dec 2026 against Discord's documentation:
- Rich Presence on Android is supported from Social SDK 1.10.
- On Android it can be set without authentication, as on desktop.
- It needs the Discord app installed and signed in, an application registered with Discord with a valid Application
  ID, and Android 7.0 or newer.

Sources: [Discord Social SDK on Mobile](https://docs.discord.com/developers/discord-social-sdk/core-concepts/mobile),
[Setting Rich Presence](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence),
[Platform Compatibility](https://docs.discord.com/developers/discord-social-sdk/core-concepts/platform-compatibility),
[1.10 announcement](https://discord.com/blog/mobile-platform-support-arrives-in-discord-social-sdk).

Using that route would mean downloading Discord's SDK with ETC Labs' own developer account and adding a JNI bridge.
That's a separate decision for ETC Labs; Mochy's method needs only REPLAY's Application ID.

**Clearing the status:** it comes down when playback stops or the queue is cleared, and when the switch is turned
off. *Clear status when paused* takes it down as soon as you pause; otherwise a paused song stays up, frozen, for up
to 10 minutes.

## What ETC Labs changed

| Where | Mochy | REPLAY |
|---|---|---|
| Activity name / `{app}` placeholder | Mochy | REPLAY (`PresenceText.AppName`) |
| Gateway client label | Mochy | REPLAY |
| Logo picture | `assets/discord/v1/mochy.png` on Mochy's GitHub | `replay.png` from `ETC_DISCORD_ASSETS_BASE`; until that's set no logo is sent, so Discord shows the REPLAY application's own icon |
| Play/pause status rings | Mochy's GitHub | ETC's copy once `ETC_DISCORD_ASSETS_BASE` is set, until then upstream's (they carry no branding) |
| "Open Mochy" button | Mochy's GitHub page | "Open REPLAY" → `ETC_WEBSITE_URL`, else `ETC_SOURCE_URL`; with neither set the button is left off rather than pointed at a made-up page |
| Uploaded picture names | mochy.gif/png/jpg | etc-music.gif/png/jpg |
| Privacy | none | switches below |

The saved setting for that button keeps its old value name (`MOCHY`) so settings brought over from Mochy still load.

## Privacy switches (Settings, Integrations, Discord, *What friends can see*)

Anyone who can see a Discord profile sees its status, so each part can be kept private. All are on by default, and the
page says so.

| Switch | Off means |
|---|---|
| Enable Discord status | the existing main switch: nothing is shown and the status is cleared |
| Show the song | no title, album or song links; a name line that used `{name}` becomes just "REPLAY" |
| Show the artist | no artist; a name line that used `{artist}` becomes just "REPLAY" |
| Show album artwork | the REPLAY logo instead of artwork (or your own picture, if you chose one) |
| Show playback progress | no bar or times |
| Show buttons | no buttons |
| Clear on pause | the existing switch: the status goes the moment music pauses (it always goes when playback stops) |

The parts that are switched off are removed from the data before the activity is built
(`PresenceActivity.build`), so they can't reach Discord through any template or button.

## Setting up REPLAY's Discord application (ETC Labs, once)

1. <https://discord.com/developers/applications> → New Application → name it **REPLAY** (this is the name Discord
   shows in "Listening to …") and give it the REPLAY icon.
2. OAuth2: add the redirect `discord-<APPLICATION_ID>:/authorize/callback` and turn on **Public Client**
   (PKCE without a secret).
3. Enable the Social SDK for the application so the `sdk.social_layer_presence` scope is allowed.
4. Put the application id in `local.properties` as `DISCORD_CLIENT_ID=<APPLICATION_ID>` and build.
5. Optional: host `assets/discord/v1/` publicly (for example on REPLAY's GitHub) and set
   `ETC_DISCORD_ASSETS_BASE` to that folder.

Without `DISCORD_CLIENT_ID`, Settings → Integrations → Discord shows an **Awaiting configuration** card listing
these steps, and nothing else: no status preview, no made-up song and no login button. REPLAY sends nothing to
Discord. With it, the page previews only what's actually playing; with nothing playing, it says so. Only ETC Labs
can create the application, so it can't be done from the code. Nothing has been invented in its place.

## Testing status

Not yet tested end to end: no REPLAY Discord application id exists for this build, and no device was connected
during the build session. The test plan (installed/not installed/signed out, network loss, track changes,
pause/resume, background, restart, switch off, and confirming from a second Discord account that the status is
visible) is in [STATUS.md](STATUS.md).

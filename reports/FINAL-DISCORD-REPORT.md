# REPLAY: Discord Rich Presence on Android (final report)

14 Dec 2026. Everything below was observed on real devices or read from files; nothing is assumed.

## 1. Result

**Discord Rich Presence from REPLAY on Android works.** It was observed in Discord itself, on the Discord app on the
owner's Samsung A36 (opened read-only: screenshots, nothing installed or changed), on the etcofficials profile, while
REPLAY 1.2.0-beta played on the OPPO CPH2179 (Android 10):

| Required | Seen in Discord |
|---|---|
| Activity type | "Listening to REPLAY" ✔ |
| Details = song title | "Luxury" ✔ |
| State = artist | "Cheema Y, Gur Sidhu" ✔ |
| Large image = album artwork | the song's cover ✔ |
| Timestamps | "♫ 2:18", counting up ✔ |
| Small image = REPLAY logo | **not visible.** Discord's mobile profile card doesn't draw small images, so this needs a look in desktop Discord. |

Evidence: `reports/evidence/discord-android-presence-playing.png` (the activity card only; messages and other private
details left out).

**Not yet tested:**
- pause, resume, seek, track change, stop, disconnect, reconnect and restart. The OPPO was unplugged before these
  could run; they're in the plan for the next OPPO session.
- the desktop view of the small image.
- the "Listen with me" button (section 6).

## 2. The implementation used

The **existing Mochy-derived implementation**, unchanged in mechanism:

1. OAuth2 authorisation code with PKCE in the browser: public client, no secret in the app, a random `state` that's
   checked, per-attempt transactions.
2. The code is exchanged at `/oauth2/token`; tokens are stored locally and never logged.
3. A WebSocket to Discord's gateway, identifying with the OAuth token, sending the activity (op 3) on playback changes.

The scopes are `openid sdk.social_layer_presence` (plus `identify`, which is accepted and used only to show the
linked account's name and picture). No user tokens, no self-bot, no bypass.

## 3. OAuth on the OPPO (exact results)

Tested from the owner's signed-in browser against REPLAY's application `1581739037344014497`, redirect
`discord-1581739037344014497:/authorize/callback`. The code in every redirect is redacted here.

| When | Scopes | Discord's answer |
|---|---|---|
| Before the portal changes (16:23) | `openid sdk.social_layer_presence identify` (REPLAY's own flow) | `error=invalid_scope` |
| Before the portal changes | `identify` / `openid identify` | code granted |
| Before the portal changes | `sdk.social_layer_presence` / `sdk.social_layer` / `activities.write` | `error=invalid_scope` |
| **After the team and Public Client set-up (17:22)** | `openid sdk.social_layer_presence` | **code granted** |
| **After (17:26)** | REPLAY's real "Log in with Discord" flow | **code granted, state matched, REPLAY "Connected"** |

**Root cause of `invalid_scope`:** application-side, not code. Discord would not issue presence scopes to the REPLAY
application until it was assigned to a Developer Team with Public Client on. Once those were set, the same code
worked unchanged.

The scope tests also added "Replay" with `identify` to the owner's Discord Authorized Apps. It can be removed there.

## 4. The Discord Social SDK in `G:\sdk`

**Contents:**
- One archive, `DiscordSocialSdk-1.11.25595.zip`, holding Windows, macOS, iOS and Android builds.
- Android: `lib/release/discord_partner_sdk.aar` (30 MB). Inside it:
  - native `libdiscord_partner_sdk.so` for arm64-v8a (8.7 MB), armeabi-v7a, x86 and x86_64, also packaged as a prefab
    module;
  - `discord_partner_sdk.jar` and `libwebrtc.jar`;
  - the headers `discordpp.h` and `cdiscord.h`;
  - minSdk 21;
  - a manifest that adds `RECORD_AUDIO`, `FOREGROUND_SERVICE_MICROPHONE`, `MODIFY_AUDIO_SETTINGS`, Bluetooth, an
    `AuthenticationActivity` and a microphone foreground service (for voice chat).
- A debug AAR (294 MB), Krisp noise-suppression models, and `License-Notices.txt`.
- No sample projects or API documentation are in the archive.

**Licence:**
- `License-Notices.txt` lists only the open-source parts inside the SDK (function2, jsoncpp, libuv, llhttp, …).
- The SDK itself is a closed binary under Discord's developer terms, which aren't in the archive.
- REPLAY is GPL-3.0 because it's built from Mochy Music. Shipping a closed native library linked into a GPL-3.0 app
  would need an additional permission from the copyright holders, and REPLAY can't grant that for Mochy's code.
- **So the SDK isn't added to REPLAY's build, and no SDK file is committed or published.** `third_party/` ignores
  `*.aar` and `*.zip`.

**Technically:**
- It would work: REPLAY already has an inert hook (`SocialSdkPresence` and a JNI bridge) that only builds if the AAR
  is present.
- It would also add microphone and Bluetooth permissions and about 9 MB.
- It isn't needed, because the existing route works.

## 5. Windows

The Windows desktop app keeps its own desktop-IPC Rich Presence. Nothing was changed there for Android.

## 6. Listen with me (Discord button)

- **Implemented:** a "Listen with me" button is added (first of at most two) only while all of these hold:
  - REPLAY is hosting a Listen Together session;
  - the "Allow Listen with me" privacy switch is on;
  - invitations are open and unexpired;
  - music is playing;
  - the song is from the catalogue (not from the phone's own files);
  - the Discord "show song" privacy switch is on.
- **Platform notes:**
  - Discord shows activity buttons only to *other* people, so verifying it needs a second Discord account looking at
    the host.
  - Buttons on an OAuth-token gateway activity haven't been tested yet.
  - Windows: the desktop app doesn't have Listen Together yet, so its status gets no button.

## 7. Listen Together tested on the OPPO (as a real guest)

A throwaway host account drove the session from the PC (`tools/etc/listen_host_driver.py`, deleted afterwards). The
OPPO, signed in as "never", was the guest:

| Step | Result |
|---|---|
| `replay://listen/<code>` (what the invitation page opens) | REPLAY opened **Listen with me**: host name, song with artwork, "0 listening now", **Join session** / **Not now**; the phone's own music wasn't touched |
| Join session | The phone played the host's song at the host's place (1:17.9, matching a song started at 0:40 by the server clock) |
| Host pauses at 1:40 | Guest paused at 1:40.000 after **0.44 s** |
| Host resumes at 2:30 | Guest playing at 2:30.2 after **0.35 s** |
| Host changes song | Guest switched to the new song (from its own source) at the host's place |
| Wi-Fi off 20 s while the host paused | Guest kept playing offline; **14 s after Wi-Fi returned** it caught up (paused at 2:00) |
| Host ends | Guest's music paused at once. Its screen kept "Listening with …" until the 30 s check; fixed so realtime ends it at once (in the final build) |
| Wrong code | "That invitation isn't valid. Check the code." |

**Server side:** 44/44 live checks (`tools/etc/test_listen_live.py`) and 11/11 realtime checks
(`tools/etc/test_listen_realtime_live.py`). They cover privacy, permissions, expiry, revocation, approval, leaving,
ending and rate limits.

**Not tested:**
- the Discord button seen from a second Discord account;
- Android App Links opening REPLAY directly: the `etcofficials.github.io` root repo wasn't created, because the
  permission check blocked it;
- Windows (no Listen Together there yet).

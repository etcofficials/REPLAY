# REPLAY for Android 1.4.0: fixes, features, tests (release report)

15 Dec 2026.

**Not tested on a phone.** Per the owner's instructions, no command was sent to any connected phone this round: no
install and no device test. All results below are from unit tests, live tests against the real REPLAY Cloud, code
inspection and the built APK.

## 1. Audio overlap (bug 1)

**Root cause:** REPLAY's engine has a second ExoPlayer for crossfades.
- "Blend skips" (`blendSkip`, `blendJump` and the blended queue start) started the next song on it *while the first
  kept playing*, fading it out over its length. That was the 2–3 s overlap.
- The automatic crossfade and Crossmix hand-overs did the same at the end of songs.
- Without a crossfade, ExoPlayer runs gaplessly into the next song with no pause ("starts immediately").

**Engine changes:**
- `MusicService.StrictTrackGaps`:
  - `canBlendSkip()` is always false;
  - `scheduleCrossfade()` neither schedules a crossfade nor Crossmix;
  - no second player is ever created.
- Every song pauses at its own end (`pauseAtEndOfMediaItems`). `onSongEnded()` loads the next one silently
  (`seekTo(next, 0)`) and starts it after **2 s**, respecting repeat modes and the sleep timer's "stop after this
  song". The end of the queue finishes as before.
- `onTrackGapTransition()` and `holdForGap()`: any change of song while one was being heard (Next or Previous, the
  notification and lock screen through `TransportFadingPlayer`, a queue or list pick, Listen Together) pauses the new
  song at once and starts it when 2 s have passed since the last song was heard (`TrackGap.holdMs`). Rapid skips give
  one gap.
- A listener pause during the gap cancels the start (`cancelTrackGap`); a stop or an empty queue cancels it too.
- `TransportTransitions`: in strict mode skips and picks change songs at once, with no cross-song fades.

**Tests:**
- `Release131Test`: the gap arithmetic, rapid skips, the same song or the first song, and a source check that blends
  are off and `pauseAtEndOfMediaItems` is set.
- **Audio on a device: not tested.** That includes notification, lock screen, background, buffering and rapid Next.

## 2. Account isolation (bug 2)

**Root cause:**
- `EtcAccount.signOut()` only removed the sign-in session. The library database (playlists, likes, history, so also
  the listening hours and stats), the profile name and picture, connected accounts (Discord, YouTube Music, Last.fm,
  Libre.fm, ListenBrainz), REPLAY Cloud sync state, Blend, Listen Together and taste data all stayed on the phone, so
  the next account saw them.
- The server was not the cause: all nine REPLAY Cloud user tables enable **and force** row level security with
  `auth.uid() = user_id`, and anonymous access is revoked.

**Changes (`etc/account/AccountSpaces.kt`):**
- **One library database per account:** `replay_<hash>.db`. The library already on the phone stays with whoever is
  signed in when 1.4.0 first runs, and there's a separate guest library. Account ids are hashed in file names.
- **Personal settings set aside and restored per account:** 37 DataStore keys and 4 SharedPreferences files.
- Sign-out switches to the guest space and restarts. Signing in as a different account switches and restarts, after
  any recovery codes or the setup wizard (and after setting up the cloud restore).
- **Cloud sync never runs into another account's library** (`libraryIsFor`).
- **Nothing is deleted,** on the server or the phone.

**Tests:**
- Unit: one database per account, the guest's own, no ids in file names, every personal key covered.
- Live (`test_supabase_live`, 72/72): account B can't read, write, update or delete account A's rows, and A's data is
  intact afterwards.
- **The 12-step device sequence** (log in A, log out, create B, …) **was not run.**

## 3. Autoplay drift (bug 3)

**Root cause:**
- After about 15 songs the session's radios were used up and the queue fell through to the library source, which adds
  *"what you've been playing lately"* (`quickPicks`) from any genre.
- REPLAY Intelligence's "twice nothing in a row, let the closest songs through" fallback then admitted them.
- The fallback seed was the newest queued song, often an autoplay song itself, so the style drifted further.

**Changes:**
- **`SessionCoherence`:**
  - complete metadata is required;
  - songs by the session's artists always fit;
  - otherwise the title and artist script must not clash with the session's own picks (newest picks weigh most, so a
    deliberate change of direction takes over).
- **The fallback** only admits songs from the session's own radios or artists.
- **The library source** gives only the playing song's artists' songs.
- **Seeds** come from the person's own picks first.
- **Not added:** mood, BPM or language classifiers. The catalogue doesn't provide reliable mood or language data, and
  nothing is guessed.

**Tests:** unit tests for script detection, the Tamil-in-Gurmukhi rejection, Latin titles still fitting, a change of
direction, mixed sessions, incomplete metadata, and the library source. **The long device listening sessions weren't
run.**

## 4. Gradual theming

- The player's ambient colours ease over **4.5 s** (1.4 s before); video covers still follow at 1.4 s.
- Lyrics accent 3.5 s and backdrop 4.5 s; Home accent 3.5 s and atmosphere 4.5 s.
- Palettes still come from a 32-pixel decode, at most 30 updates a second while fading. The same cover isn't
  recalculated, and the atmosphere ticks at 8 per second.

## 5. In-app updates (new)

`etc/update/ReplayUpdates.kt` and `UpdateScreens.kt`:
- **Source:** `etcofficials/REPLAY` Android releases (`android-v*`) carrying `replay-update.json`; stable by default,
  beta optional.
- **Checks before offering:**
  - this package;
  - a higher version code (no downgrade);
  - minSdk at or below this phone's;
  - an APK address on the official download path (no `..`, `?`, `#` or `@`);
  - a well-formed SHA-256;
  - a sane size;
  - the same signing certificate as installed.
- **Download:**
  - only from that address, every redirect checked (`ApkVerifier.openVerifiedConnection`);
  - resumable (Range) and cancellable;
  - free space checked;
  - exact size and SHA-256 checked, then package, signer and version code checked in the APK itself.
- **Install:** Android's installer through the FileProvider. The person always confirms; nothing installs silently.
- **UI:**
  - Settings → About REPLAY → Check for updates;
  - a quiet card on Home, with remind-me-later for 3 days;
  - progress, cancel, retry, remove;
  - an "Updated to …" note after the update.
- **Load:** a check at launch at most every 12 h, from a cache otherwise; no background service. Mochy's own
  start-up check is turned off.
- **Tests:** unit tests for accepted releases, every rejection, stable vs beta, metadata parsing and the SHA-256.
  **The end-to-end in-app install wasn't tested on a device;** the live metadata of this release is checked after
  publishing.

## 6. Tests summary

- **Unit tests (`replay22`):** 519 run, 516 passed.
  - The 2 inherited failures (Crossmix, AgslTranspiler), unchanged.
  - 1 failure in a test expectation of mine (a mixed-session case), corrected and re-run (see below).
- **Live:**
  - `test_supabase_live` 72/72;
  - `test_auth_flow_live` 42/42;
  - `test_listen_live` 44/44;
  - `test_listen_realtime_live` 11/11.
- **Re-run after the test-expectation fix:** `Release131Test` 16/16.

## 7. The release

| | |
|---|---|
| APK | `build-output/REPLAY-final.apk`, 41,720,125 bytes |
| SHA-256 | `1a8c219ea7725d5a6ea48671b412fb605c5975d5bd2a76a3c90247b0cb582d19` |
| Package / version | `com.etclabs.replay`, **1.4.0 (code 84)**, stable, minSdk 24, arm64-v8a, not debuggable, aligned |
| Signing | same certificate as every earlier REPLAY APK (`5f191730…078f`, debug key), so it installs as an update over 1.3.0 (code 83) with data kept; no database schema change |
| Secrets scan | none in the dex or resources |
| Source | commit `42182fd3` on `etcofficials/REPLAY` main |
| GitHub | https://github.com/etcofficials/REPLAY/releases/tag/android-v1.4.0. Marked **Latest** (stable), with the APK, `.sha256` and `replay-update.json`. Earlier releases kept |
| In-app update, live check | A copy of the app's rules against the live releases: installed 83 is offered 1.4.0 (84); installed 84 is offered nothing; minSdk 23 is offered nothing. The public APK downloaded at the exact size, and its SHA-256 matches |
| ETC LAB | https://etcofficials.github.io/etc-lab/software/replay/. The Download is `android-v1.4.0/REPLAY-final.apk` (HTTP 206 on a range request). Commit `3ca597f`, deploy run 49380201204 (success) |
| Backups | `REPLAY-final-1.3.0-beta-backup.apk` and `REPLAY-final-1.1.0-beta-backup.apk`; older APKs untouched |

## 8. Not done, and why

- **No device testing at all this round** (the owner's instruction). Still to verify on a phone:
  - the 2 s gap from the notification and lock screen, in the background, and while buffering;
  - the 12-step account switch;
  - long autoplay sessions;
  - the in-app download and install;
  - before-and-after battery, RAM and CPU (no measurement this round; the 1.3.0 measurements are in
    FINAL-PERFORMANCE-REPORT.md).
- **Users on 1.3.0 and older** must install 1.4.0 once by hand: their app doesn't have this updater.
- **Signing:** REPLAY is still signed with a debug key. A real release key must stay the same from then on (a key
  change would force one manual reinstall).
- **Not built:** mood, BPM or language classification. The catalogue gives no reliable data for it, and nothing is
  guessed.
- **Smart Autoplay:** it remains Mochy's existing Autoplay switch in the queue, not renamed.
- **The theming durations** were not tuned on a device.

# REPLAY for Android 1.4.1: the next song starts by itself (release report)

15 Dec 2026.

## Bug
In 1.4.0, with REPLAY in the background or the screen locked, a song ended, the next song appeared on screen, and
nothing played until Play was pressed.

## Root cause (found by reading the code; **not reproduced on a phone**, as none was connected)
- 1.4.0's gap logic pauses the player at the end of every song, seeks to the next, and starts it 2 s later with a
  coroutine `delay`.
- While the player is paused, ExoPlayer's own wake lock (`WAKE_MODE_LOCAL`, held only while playing) is released.
  With the screen off the CPU can sleep in that window, and `delay` counts awake time only, so the start doesn't
  fire until something wakes the phone. The queue has advanced (so the screen shows the next song) but nothing is
  playing.
- Two weaker faults made it worse:
  - any stray `playWhenReady=false` callback cancelled the pending start for good;
  - a duplicate end-of-song report was not guarded and could skip a song.
- Audio focus (requested again when play begins), the sleep timer, Listen Together and the media session were
  checked and are not the cause.

## Fix
- **A partial wake lock** is held through the gap (the gap plus 6 s, always released).
- **`GapGate`:** the start time is kept on `elapsedRealtime`, which counts through sleep. Any player event starts a
  song that is already due, and the timer does too.
- **Duplicate end-of-song reports** inside 1.5 s, or while a start is pending, are ignored.
- **A pause caused by audio focus** or by our own resume no longer cancels the start. A user pause still does
  (manual pause is respected), and the sleep timer's "stop after this song" still stops.
- **The queue's last song and Autoplay** are unchanged.
- **Unchanged:**
  - the 2 s silence;
  - no second player;
  - autoplay session coherence;
  - account isolation;
  - Discord presence.

## Tests
- `GapGateTest` 6/6: due time, a gap that ended during sleep, started once, a pause cancels it, duplicate reports,
  and a source check for the wake lock and the catch-up.
  - Its first run **found a bug in my own new code** (a first-ever song end was wrongly treated as a duplicate).
  - That was fixed before the release was built, and the tests re-run: passed.
- `Release131Test` 16/16 (the single-player rule, account spaces, autoplay coherence, updater rules).
- Full unit suite: 525 run; the only failures were the 2 inherited ones (Crossmix, AgslTranspiler) and the 2 gate
  cases above, fixed.
- **Device tests: none** (no phone connected). Not done: foreground, background, locked-screen and notification
  completion; rapid Next; buffering; queue exhaustion with Autoplay on and off. The listed scenarios are covered
  only by the logic tests above.

## Release
| | |
|---|---|
| APK | `build-output/REPLAY-final.apk`, 41,720,125 bytes |
| SHA-256 | `839a5bef952a7679e9b5a82b474122cbe470254b6e687a8a72092a4068e7f718` |
| Version | **1.4.1 (code 85)**, stable, minSdk 24, arm64-v8a, not debuggable, zipalign OK, no secrets in the dex |
| Signing | same certificate as every earlier REPLAY APK (`5f191730…078f`), so it updates 1.4.0 in place with data kept |
| GitHub | https://github.com/etcofficials/REPLAY/releases/tag/android-v1.4.1 (Latest, stable): APK, `.sha256`, `replay-update.json`. All earlier releases kept |
| Update metadata | `replay-update.json`: 1.4.1, code 85, official URL, 41,720,125 bytes, matching SHA-256, minSdk 24, stable |
| In-app offer, checked live | the app's rules applied to the live releases: 1.4.0 (84) is offered 1.4.1 (85); 1.4.1 (85) is offered nothing; the download matches its size and SHA-256 |
| ETC LAB | https://etcofficials.github.io/etc-lab/software/replay/ lists 1.4.1; download HTTP 206; deploy run 49453541656 (success) |
| Backups | `REPLAY-final-1.4.0-backup.apk`, `-1.3.0-beta-`, `-1.1.0-beta-`; `replay-update-1.4.0.json` |

## Not verified
- **The end-to-end update on a device:**
  - installing 1.4.0, seeing the offer, downloading with progress, the Android install hand-off, data kept after
    the update, and 1.4.1 launching.
  - Each stage is covered only by unit tests and the live metadata check above.
- **Whether the next song now starts on its own when locked.** The fix targets the cause found in the code; it
  needs a real listen on a phone.
- Users on 1.3.0 or older install 1.4.1 by hand once (they don't have the updater).

# REPLAY performance, battery and heat report

13 Dec 2026, phase 6 FAST build.

**Nothing here was measured on a phone.** No test phone has been authorised, so there are no device numbers: no
frame times, temperatures, mAh, CPU percentages or memory readings. This report covers:
- what the source does, and what changed in phase 6;
- how to measure each point (in [PHYSICAL-DEVICE-TESTS.md](PHYSICAL-DEVICE-TESTS.md), items 28–32).

Heat and battery can't be called fixed until they're measured on the older test phone. The earlier phases' full
breakdown (RAM, CPU, GPU, startup, audio, storage) is in `build-output/REPLAY-performance-report.md`. Everything
there still applies.

## Phase 6 changes for performance, all without removing a feature or effect

| Change | Where | Effect, from the source |
|---|---|---|
| **Motion level.** Battery Saver or a moderately warm phone (thermal status ≥ moderate) halves the step rate of the REPLAY player's ambient clock (a step every 30 ms becomes every 60 ms while playing) and slows its spectrum loop from a step every 12 ms to every 33 ms. A severely hot phone (≥ severe) or Android's "remove animations" rests those decorative loops on their still frame. | `etc/perf/ReplayMotion.kt`, `etc/player/ReplayPlayer.kt` | less GPU and CPU exactly when the phone is hot or saving battery. Playback, lyrics timing and controls are untouched. |
| Motion level is event-driven: one thermal listener and one Battery Saver broadcast receiver for the app's life | `ReplayMotion.kt` | no polling, no wake-ups |
| The REPLAY player under its lyrics page isn't drawn once the page fully covers it | `ReplayPlayer.kt` | no double drawing while reading lyrics |
| The lyrics page works out the sung line in a derived state | `etc/player/ReplayLyricsPage.kt` | it recomposes once per line change, not every frame. The seek line and spectrum draw in their own layers. |
| Autoplay reranking reads track analysis from memory only (it used to be able to hit disk on the main thread) | `playback/MusicService.kt` (`analysisInMemory`) | no main-thread disk reads during queue refills |
| The REPLAY Intelligence taste profile is built once and cached; session updates are O(1) | `etc/intel/ReplayIntelligence.kt` | no history scans per song |
| Mixes, Home, Library and Profile counts run as single SQL queries off the main thread (`Dispatchers.IO`) | `etc/intel/ReplayMixes.kt`, `etc/home/ReplayHome.kt`, `etc/library/ReplayLibrary.kt` | UI never waits on the database |
| Artwork accent changes animate one colour per screen (400 ms), not the whole app theme | Home, Profile, Library, lyrics page | the app's theme doesn't recompose on every animation frame |

## Where heat can still come from

Unchanged from phase 5. The likeliest source is the open, playing REPLAY player on a 120 Hz screen: shader backdrop,
artwork light and live spectrum together. Phase 6 adds the motion level, which steps those down as soon as Android
reports the phone warming up or Battery Saver is on.

Everything decorative stops while:
- the player is collapsed;
- the app is hidden;
- the screen is off.

Background playback costs the same as Mochy's: the same ExoPlayer pipeline, with a local wake lock during playback only.

## How to measure (older test phone, once authorised)

| What | How |
|---|---|
| Battery temperature over 30 minutes of playback with the player open | `adb shell dumpsys battery` at 0, 15 and 30 minutes |
| Same with Battery Saver on | as above. The motion level should show Reduced: the backdrop visibly steps more slowly. |
| Frame times with the player open | `adb shell dumpsys gfxinfo com.etclabs.replay framestats` |
| Memory, idle and playing | `adb shell dumpsys meminfo com.etclabs.replay` |
| Cold start | `adb shell am start -W com.etclabs.replay/com.mochyy.mochymusic.MainActivity` |
| Screen-off battery use against Mochy | Android battery usage screen after 30 minutes each |

## APK

The APK's size and contents are in [BUILD-REPORT.md](BUILD-REPORT.md).

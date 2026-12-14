# REPLAY performance and battery: final report (1.3.0-beta)

14 Dec 2026. The earlier 1.1.0 version of this report is in git history.

**Device:**
- OPPO CPH2179, Android 10 (API 29), MediaTek MT6765, 3.9 GB RAM, 720×1600.
- Brightness 587/1023 (auto on), Wi-Fi, battery 93–100% and **charging over USB throughout**.

These are this one older phone's numbers, not a general benchmark. "Before" is REPLAY 1.2.0-beta (release build).
"After" is the 1.3.0 code as a test build (not R8-optimised) unless marked otherwise.

## Measured

| Measurement | Before | After | Method |
|---|---|---|---|
| Home idle, nothing playing: frames in 10 s | 670 (~67/s) | **82 (~8/s)** | `dumpsys gfxinfo` reset, wait 10 s |
| Home idle: janky frames | 20.9% | **0%** | same |
| Home idle: app CPU (`top`, 3 samples) | 95.0 / 100 / 100% | **15.5 / 20.4 / 11.7%** | `top -b -n 1` |
| Home scroll, 12 swipes: janky frames | 58.3% | **9.1%** | gfxinfo |
| Home scroll: median / 90th / 99th percentile frame | 17 / 20 / 48 ms | **8 / 16** / 73 ms | gfxinfo |
| Cold start (`am start -W`) | 1.59–1.87 s | 2.9 s (unoptimised test build; release below) | 3 runs |
| Memory, total PSS | 336 MB (idle Home) | 578 MB (test build, right after playback) | `dumpsys meminfo`; not comparable |
| Discord connections on a mix start | 5 closes in 5 s | to confirm on the final build | logcat |

## Causes and fixes

- **Home redrew about 60 times a second, forever.**
  - Cause: the 24-second "atmosphere" drift and the leaf sway used endless display-rate animations, so the whole
    page redrew continuously. On this phone that meant about 100% of one core with nothing happening.
  - Fix: `rememberSwayClock` ticks at a fixed low rate (atmosphere 8/s; leaves and now-playing bars 20/s; half under
    Reduced motion), still pausing when the page isn't in front and stopping under Minimal motion. The look is
    unchanged.
- **Discord reconnected on every song change.**
  - Cause: the player is idle for a moment between songs, so the status was hidden and the connection closed and
    reopened.
  - Fix: a 3-second grace that a new song cancels.
- **Mix pages could stall for ever** (the lock deadlock). They no longer hold work; a 45-second limit applies.
- **Fewer wasted requests:**
  - catalogue requests at launch wait for the pack instead of failing and being retried;
  - Listen Together uses realtime pushes (a 25 s heartbeat) plus one state read every 30 s, with no polling loop.
- **Home library rows reload only when the database changes** (debounced 1 s).

## Battery

- **Not measured.** The phone was charging over USB the whole session, so no drain figure exists and none is
  claimed.
- **Estimate (not a measurement):** taking an idle Home from about 100% of one core to about 15% removes the largest
  avoidable drain found, whenever REPLAY's Home is on screen.
- A real battery test needs the phone unplugged, a fixed brightness and comparable runs of each scenario.

## Release build

Cold start and memory get re-measured on the final release build (R8-optimised), in FINAL-RELEASE-REPORT.md.

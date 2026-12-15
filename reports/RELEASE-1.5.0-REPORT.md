# REPLAY 1.5.0 (code 86): release report

## Playback (the bug reported)
- Cause found in the code: the gap between songs had no single owner, so a late timer or callback from an earlier gap could
  start, or cancel, a newer song, and a paused phone could hold the timer up. Fix: `GapGate` generations (from the saved
  worktree patch, reviewed and applied), a wake lock owned by the generation that took it, and any player event
  starts a song that is due. The 2 s gap and the single-player rule are unchanged.
- **Device-tested, OPPO CPH2179, Android 10:** 20 natural song endings with the screen on and 15 with the screen off
  (5 on the first release build, 5 more, 5 on the final APK). Every one started the next song with no touch. Timings in the
  log are coarse (each phone query takes 1 to 4 s) so "about 2 s" is the claim, not an exact figure.
- Not tested: doze after long idle, Bluetooth, a call or focus loss during the gap.

## Home look and smoothness
- Built: aurora, glowing search bar, moving tile edge light, profile ring, light sweeps over the logo and the name.
- No loop seam: 30 screenshots over 40 s showed continuous change with no jump.
- Every light is in its own layer, they share one clock that only runs while read, and sweeps request frames only while
  sweeping.
- **Measured and not improved:** idle load on the test phone stayed at about 75 to 85% of one core on the render thread, with
  60 to 97% janky frames, and the same on Library and Settings. So the cost is the glass bars' blur (a GL fallback on
  Android 10) re-rendering about 30 times a second, not Home's lights. Cause of that re-render is not yet found.
  `crossmix-analysis` (the seek-bar waveform analysis) also used about 55% of a core while songs played.
  Battery and heat were not measured.

## Other
- Community & Support page: tested on the phone. Discord falls back to the browser when the Discord app is absent; the
  e-mail opens Gmail's compose window (recipient not read on screen). Instagram not separately tapped.
- Unit tests: SongTheme, GapGate, Recap, Community pass. Full suite earlier: 547 run, 2 inherited failures (Crossmix,
  AgslTranspiler: Mochy's own tests, in code not touched here).
- Not tested on a device: Discord after signing in, Listen along, Create playlist, the Recap screens, the in-app update.

## Release
| | |
|---|---|
| APK | `build-output/REPLAY-final.apk`, 41,770,721 bytes |
| SHA-256 | `90289560af8918cc00b3162b5577ea6b62734860737353ba5e6dce4deba6d3f3` |
| Version | 1.5.0 (86), stable, minSdk 24, arm64-v8a, not debuggable, zipalign OK |
| Signing | the same certificate as every earlier REPLAY APK (`5f191730…078f`), so it updates in place. **It is the PC's debug key**: no production keystore exists, and a different key would stop every installed REPLAY from updating. A real release key is still to be made. |

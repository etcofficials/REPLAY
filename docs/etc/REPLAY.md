# REPLAY phase: rebrand, intro, player, performance

What changed when ETC Music became **REPLAY — Your music. Your moment.** by ETC Labs. Backup of the state before this
phase: git tag `etc-music-phase1` (commit `bcd2d9f4`).

## 1. Identity

- Name **REPLAY**, developer and publisher ETC Labs, tagline "Your music. Your moment."
- Application id `com.etclabs.replay` (debug: `com.etclabs.replay.debug`). The ETC Music debug build
  (`com.etclabs.etcmusic.debug`) is a different app; uninstall it by hand if it's still on a phone.
- URL schemes `replay-backup://`, `replay-modules://`, `replay-auth://callback`; folders `Music/REPLAY`,
  `REPLAY Backups`, `replay-preserve`; backups `replay-backup-*.zip`; Discord logo `replay.png`.
- Every user-facing string says REPLAY (`tools/etc-rebrand/rebrand_strings.py`, 1,700+ strings across all languages).
  "Mochy" remains only where it must: the credits and attribution GPL-3.0 and Mochy's AGENTS.md require (About,
  Profile/About credits, the donation page for Mochy's developer, the Wrapped thank-you), and the migration screens
  that name the app the library comes from.
- Mochy's Module Store and its Discord-only module feed are switched off the way upstream tells forks to
  (`ModuleFeed.FeedUrl = ""`): they only ever answered official Mochy builds. Adding modules from a link or a file
  is unchanged.
- The Profile page's community banner pointed at Mochy's Discord server; it now opens REPLAY's community from
  `ETC_COMMUNITY_URL` and stays hidden until that's set.
- REPLAY Account ("powered by ETC Labs") and REPLAY Cloud are the names of the sign-in and sync features.

## 2. Logo

After ETC Labs' icon reference: a play triangle drawn as a ribbon, its lower edge lit violet `#A07BFF`, between two
short audio waves, on near-black `#0E0B14`. One definition (`tools/etc-rebrand/make_icons.py`) draws the adaptive
launcher icon (with a dark rim so it still reads on the white and cream icon colours), the themed/outline icons, the
splash, the in-app logo, the notification icon, the Home tab, the share stamp, the legacy PNGs, the TV banner
(with the REPLAY wordmark and "BY ETC LABS"), the store icon and the Discord logo.

## 3. Opening animation

Built into Mochy's existing launch sequence (`ui/launch/LaunchIntro.kt`), which already plays on every fresh launch
from the launcher, never on navigation or a recreated activity, and lets the player service, theme and home screen
start underneath while it plays:

1. the system splash shows the REPLAY mark on black, and the app's overlay draws the identical frame;
2. the waves either side start moving (drawn natively each frame, about 80 points);
3. "REPLAY" rises in under the mark, then "BY ETC LABS";
4. after at least 650 ms, the mark flies into the home screen's logo while the words and the black fade out.

On a fast start that's about 1.3 s in all; a slow start is never made slower (the mark waits for the app either way,
as Mochy's did). Playback is never touched. No video, Lottie or bitmap animation is used.

## 4. Player

The default player (Flagship) keeps every function. Changes:

- **Controls:** a new default layout, **REPLAY** — shuffle, previous, play/pause, next, repeat. The skips are 18 dp
  glyphs on 52 dp targets, play is a 64 dp glass circle (72 dp target), shuffle and repeat are 40 dp glass chips
  (48 dp targets) lit with the artwork's colour when on. Holding a skip still plays at 0.5×/2×. The ring around play
  takes the artwork's accent colour, turns once and brightens when playback starts or stops, and is otherwise
  still (no per-frame cost while playing or closed). The three earlier layouts are still in the player editor.
- **Waveform timeline:** above the default seek bar, a line across the whole song, lit up to the current position.
  When the song has been analysed by Mochy's crossmix engine it's the song's **real loudness** and it moves at the
  song's **real tempo**; otherwise it's a decorative shape chosen from the song's id (stable per song) and doesn't
  claim to be audio data. A new song's line grows out of the last one. It animates only while the player is open and
  playing (about 30 fps, redrawing only itself), and can be kept still in Performance & Battery.
- **Background:** the Flagship's existing default, *Ambient*, already does what the reference asks: it takes tones
  from each song's artwork, caches them (48 songs), drifts them slowly and cross-fades to the next song over 1.4 s.
  It was kept as is.

Not done from the reference: the "Playing / Lyrics / Details" pill tabs, the REPLAY wordmark header inside the
player, the bottom row of cast/EQ/sleep-timer icons and the redesigned Up Next card. Those functions exist in the
player already (chevron menu, lyrics and queue pages); restyling them is a larger change to the player layout and
its editor and wasn't attempted in this build.

## 5. Performance

No device profiling was possible in this phase (the instructions ruled out using the phone), so **no before/after
measurements exist** and none are claimed. What was done instead:

**Audit findings**

| Finding | Evidence | Action |
|---|---|---|
| The APK that was tested is a **debug** build. Debug builds are debuggable, which stops ART from using ahead-of-time compiled code and Mochy's baseline profile, and Compose keeps per-composable source information in them | `app/build.gradle.kts` (`isDebuggable = true`, `includeSourceInformation` only off for release-like builds); Mochy's README: "A debug build … is also a bit slower to run. Judge smoothness on a release build"; `LaunchIntro.kt`: "a debug build can take a couple of seconds" | Judge smoothness on the **fast** or **release** build type, not debug (see below) |
| REPLAY's own start-up hook read a preferences file on the main thread | `App.kt` | moved to a background dispatcher |
| The waveform needs the crossmix analysis, which is read from disk | `MusicService.cachedTrackAnalysis` → `cachedFromDisk` | read on `Dispatchers.IO`, once per song |
| Preference reads in UI code (`dataStore.get`) | `utils/DataStore.kt` | already served from Mochy's in-memory `PreferencesCache`; nothing to change |
| Ambient background colour extraction | `ui/player/flagship/AmbientColors.kt` | already cached (LRU of 48 songs) and publishes at most 30 colour updates a second while fading; nothing to change |
| Seek bar and player animations while the player is collapsed | `PlayerProgressSlider(active=…)`, flagship pages | already paused when hidden; REPLAY's waveform follows the same `active` flag |
| REPLAY Cloud background work | `EtcCloudSyncWorker` | runs only when sync is on, only with a network, on a chosen schedule (6 h, daily, or only on open/leave) |

**Build types**

| Build | Debuggable | ART uses baseline profile | Minified | Use it for |
|---|---|---|---|---|
| debug (`REPLAY-debug.apk`) | yes | no | no | development only; noticeably slower |
| fast (`assembleArm64FossFast`) | no | yes | no | judging smoothness quickly |
| release (`assembleArm64FossRelease`) | no | yes | R8 | what users get |

**Measuring it properly (next step, needs the phone):** cold and warm start with
`adb shell am start -W -n com.etclabs.replay/com.mochyy.mochymusic.MainActivity`; frame stats with
`adb shell dumpsys gfxinfo com.etclabs.replay framestats`; memory with `dumpsys meminfo`; CPU, wakeups and battery
with a Perfetto trace and Battery Historian; each on the release build, against Mochy 10.2.1 release on the same phone.

## 6. Performance & Battery settings

Settings, **Performance & Battery**: animated waveform on/off; REPLAY Cloud sync every 6 hours / once a day / only
when REPLAY opens or closes; shortcuts to Discord status and to artwork cache and storage. Defaults are the full
experience.

## 7. Migration and updating Mochy in place

Re-checked for this phase:

- Mochy 10.x is `com.mochy.mochymusic`, signed with realidkroo's private release key; Mochy 8.x (the version on the
  ETC Labs test phone, 8.5.2) is `com.mochyy.mochymusic`, signed with the maintainer's own machine debug key. No
  keystore has ever been committed to the repository (`git log --all` on every keystore path is empty).
- Android installs an APK over an existing app only when the id **and** the signing certificate match. REPLAY can't
  have either without realidkroo signing REPLAY builds for ETC Labs, which they don't offer. So REPLAY installs
  next to Mochy, and that can't be changed from ETC Labs' side.
- The supported path is Mochy's own export: Mochy Settings → Storage → Export user data, then REPLAY's first
  screen **Switching from Mochy? → Import Existing Backup**. It carries the whole library database and settings,
  validates the file, refuses unsupported versions with a reason, never touches Mochy, and ends with a report of what
  came over and what didn't. Details: [MIGRATION.md](MIGRATION.md).
- Not yet tested with a real Mochy export on a device.

---

# Phase 3: REPLAY's own player, account onboarding, legacy profiles

Backup of the state before this phase: git tag `replay-phase3-start`.

## 8. REPLAY's own player (the default)

A new player style, **REPLAY** (`etc/player/ReplayPlayer.kt`), drawn after the reference image
`G:\ETC MUSIC\Neon Replay Music Player UI.png`. It's the default for new installs and the first card in the
player selector. Mochy's other styles, Flagship included, are all still there. It sits inside the real player
sheet like Mochy's own alternate styles: swipe down to close, swipe sideways to change songs, double-tap to pause.
Top to bottom:

| Part | What it does |
|---|---|
| Close, REPLAY wordmark, BY ETC LABS, more | The wordmark is drawn, not typed: thin geometric strokes, a spineless E, and the A as the logo's play triangle with its lit violet edge. The same wordmark is in the opening animation and the welcome page. *More* opens Mochy's full player menu. |
| Playing / Lyrics / Details | A glass pill whose highlight slides to the tab. Lyrics opens Mochy's lyrics page, Details the song details, and the pill slides back to Playing when they close. |
| Cover | Large and rounded, on a dark record whose rim catches the song's colours either side. The rim light turns slowly while the music plays. The cover's edge glows in the palette, swelling a little with the bass when the sound can be read. Songs change with Mochy's sliding crossfade. Tap for details. |
| Title, artist, format | The title is in Playfair Display, a high-contrast serif bundled under the SIL OFL, next to small bars that move while playing. The format chip (for example "AAC 256 kbps") comes from the decoder and the stream's own record, and isn't shown until it's known. The heart likes the song, with a warm glow and a pop; the other button adds to a playlist. |
| Timeline | A crest over a thin line lit to the playhead, with the times below. Tap or drag anywhere to seek. While Mochy's analyser can hear the music, the crest is the **real live spectrum** (low notes left, high notes right). Otherwise it's the song's own shape lit to the playhead: its real loudness once Mochy's crossmix has analysed the song, or a decorative shape that's the same every time for that song. The two fade into each other; nothing claims to be audio data that isn't. |
| Controls | Shuffle, previous, play/pause, next, repeat. The glass chips are lit when shuffle or repeat is on. Play is a 74 dp glass circle in a liquid glow of the song's colours that moves with the backdrop's clock and the bass. Holding a skip still plays at 0.5×/2×. |
| Utility row | Output (Mochy's output/cast sheet), Equalizer (Mochy's EQ), Speed and pitch, Sleep timer (lit while set). Every button opens a real sheet. |
| Up Next | A glass panel with the design's raised tab, showing the real next song, a button that plays it now, and an arrow to the full queue. Tap it and it opens upwards with the next four songs, any of which plays when tapped. |
| Background | Mochy's moving artwork colours, plus two soft pools of the song's palette that drift and swell a little with the bass, plus a veil that keeps text readable. |

**Palette:** each song gets a primary (the artwork's most colourful tone), a secondary (one far round the colour
wheel, or a neighbour for single-hue art), a light accent between them, and charcoal and silver for colourless
artwork. It's worked out from the tones Mochy's backdrop already reads and caches per picture (48 pictures), so no
picture is analysed twice. A new song's colours fade over 1.4 s.

**Sideways:** the cover and tabs sit on the left, everything else on the right; the queue button replaces the sleep
timer there.

## 9. Efficiency of the new player

- Every loop stops while the player is collapsed, covered by the lyrics page, or the app is out of sight.
- The colours and motion follow the backdrop's existing 30-steps-a-second clock. The live spectrum steps at most
  about 60 times a second, whatever the screen rate. With no readable sound it checks twice a second and redraws
  nothing.
- Each moving part has its own layer, so a step re-records only that part. The background pools are drawn at
  quarter resolution like Mochy's backdrop. Glows are layered strokes, never a blur pass. Drawing allocates no
  arrays.
- The Flagship's waveform (earlier phase) now sleeps between its 30 steps instead of waking on every frame, and
  reuses its array.

## 10. First start: Welcome to REPLAY

After the terms there's a new page with *Continue with Google* and *Continue as guest*; see [CLOUD.md](CLOUD.md).

## 11. Legacy profiles

Kurox's 33 h 24 min from Mochy 8.5.2 can be restored to their REPLAY Account with a server-checked, single-use
recovery code. The code is in no file. See [CLOUD.md](CLOUD.md#reserved-legacy-profiles-kurox).

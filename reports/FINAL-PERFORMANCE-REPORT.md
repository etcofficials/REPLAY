# REPLAY final performance and battery audit

14 Dec 2026.

## Measurements
**No runtime measurements were taken.** CPU, RAM, GPU and frame times, cold and warm startup, network volume and
battery all need the app running on a device, and none was available:

- **No phone:** no test phone is authorised. The primary Galaxy A36 is excluded on purpose.
- **No useful emulator:** this PC has no emulator system image. The APK is also arm64-only, so an x86 emulator would
  run it through translation, and its numbers wouldn't represent a phone.

Everything below is a **code-level audit**: what the code does, not what was measured.

### Still needed (on an authorised test phone)
| Test | How |
|---|---|
| Cold and warm start, time to first playable content | `adb shell am start -W`; the Macrobenchmark startup test |
| Frame time and jank (Home, Search, Profile, Settings, lyrics scrolling) | `adb shell dumpsys gfxinfo com.etclabs.replay framestats`, Perfetto (the FAST build is profileable) |
| Memory: start, idle, playback, after long use | `adb shell dumpsys meminfo com.etclabs.replay`, the Android Studio profiler |
| CPU: idle, playback, scrolling | Perfetto CPU tracks |
| Battery: idle, screen-on and screen-off playback, long listening | `dumpsys batterystats` over a timed run: record device, Android version, duration and start/end levels |
| Network: requests and data | the Android Studio network inspector |

## Code-level audit

### Animation and rendering
| Area | What the code does |
|---|---|
| Leaf sway (Search, Settings, Profile) | One slow clock, **only while the page is resumed**; halved on Battery Saver or heat, off under minimal motion. Each cluster draws in its own layer, so only that canvas redraws. Vector paths, no bitmaps |
| Opening sequences | One `Animatable` per page, read in `graphicsLayer` (draw phase, no recomposition), played once per visit |
| Section reveals (Home, Settings) | Once per section, remembered across scrolling and rotation |
| Backdrops (organic bands, night workspace, dusk scenes) | Drawn once per size (`drawWithCache`); the moon's glow follows the leaf clock and stops with it |
| Lyrics backdrop | The cover decoded at **40 px** and stretched: a blur with no blur effect running. Palette colours ease on song change only |
| Word-by-word lyrics | Recomposes at word boundaries (a derived state), not every frame. Only the active line uses per-word layout |
| Soft focus on far lyric lines | `Modifier.blur(1.6dp)` on Android 12+ under full motion only. **Measure on a mid-range phone**; drop it if it costs frames |
| Live spectrum | Stops when paused or not on screen. When there's nothing to analyse, it redraws nothing and checks twice a second |
| Waveform swell | Stops when paused or out of sight; sleeps between steps rather than waking every frame |
| Placeholders | Static shapes, no shimmer loops |

### Images
- **Coil:** decodes off the main thread at each slot's size; requests are remembered per URL; crossfades are short.
- **Cached for the session:** mood and genre covers (existing cache), moment covers.
- **Palettes:** the player's palette is worked out once per picture and cached (the existing ambient colour cache).

### Network
| What | Behaviour |
|---|---|
| Catalogue home feed | cached 30 min, shared by the home and REPLAY Intelligence |
| New releases | cached 6 h |
| Suggestions | cached 2 h |
| Library mixes | cached 2 h; catalogue mixes 6 h |
| AI and moment mixes | made only when opened, not on the home |
| Lyrics search (LRCLIB) | only on the Lyrics tab, cached per query for the session |
| Search filters | each fetched once per query (the existing per-filter cache) |
| Cloud sync | periodic every few hours with an "online" constraint, plus on change; no polling |

### Background work and wake locks
| Item | Finding |
|---|---|
| WorkManager | REPLAY Cloud sync (hours, online only); cloud backup (the user's own schedule, if turned on) |
| Wake locks | ExoPlayer's local wake mode during playback (needed for screen-off playback); a partial lock only while streaming to a linked device (`StreamLocks`) |
| Long-running loops | the Discord gateway heartbeat, only while Discord status is on (the protocol requires it); casting and update downloads only while active |
| Sensors and location | none used for features |
| Lifecycle | home state is collected with `collectAsStateWithLifecycle` (stops in the background); the leaf clock stops on pause |

### Adaptive performance
`ReplayMotion` follows Battery Saver, thermal status and Android's animation setting. Every new animation respects
its three levels (full, reduced, minimal).

## Risks to check on a device
1. The lyric soft-focus blur on mid-range Android 12+ phones.
2. Home scroll with every section loaded (several nested carousels).
3. The Search landing page's first open: three catalogue calls plus covers.
4. Memory after a long session with many covers (Coil's default memory cache bounds it).

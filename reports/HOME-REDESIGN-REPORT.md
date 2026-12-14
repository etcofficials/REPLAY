# REPLAY home redesign: discovery first

14 Dec 2026. Source changes only. **No APK was built or replaced**, and nothing was published.

## What changed

### Order (new)
1. Wordmark, "BY ETC LABS", profile picture; greeting, name and tagline.
2. Search.
3. Shortcuts, scrolling sideways: Liked, Playlists, Albums, Artists, History, Downloads, with real counts.
4. **Suggested for You**: songs with artwork, title, artist, a play button and the reason for each.
5. **Recently Played**, with See All (History) and a friendly empty state.
6. **New Releases**: the catalogue's new albums, with See All (the existing New Releases screen).
7. **Made for You.**
8. **Your Mixes.**
9. **AI Playlists.**
10. **Browse by Mood**: 12 moods and More.
11. **Your Playlists**, with See All.
12. **Blend.**
13. **More from the catalogue**: up to 3 of the catalogue's own album and playlist shelves, under its own names.

### Where every section's content comes from (nothing invented)
| Section | Source |
|---|---|
| Suggested for You | `ReplayMixes.suggestions()`, new. See the table below |
| Recently Played | this phone's play history |
| New Releases | `CatalogBackend.newReleaseAlbums()`: title, artists and artwork as given, and a year only when the catalogue gives one (no dates are shown, since none are provided) |
| Made for You | REPLAY Intelligence's Super Mix ("Recommended for you"), Mix 1 ("Based on your listening"), Mix 2 ("Discover something new") and the Daylist. These exist only with enough history. For someone new, the catalogue's own playlists from its home feed, labelled with the catalogue's shelf name |
| Your Mixes | Mix 1, Mix 2 and Daily Mix when there's history for them; Romantic, Chill, Focus, Workout, Late Night and Weekend mixes made from the catalogue's moods when opened. Those are marked **STARTER** for someone without enough history |
| AI Playlists | Discover, Punjabi, Phonk, Lo-fi, Mood (for the time of day), Focus, Workout, Romantic, and a Custom AI Playlist where you type a few words. Each is made when opened (below) |
| Browse by Mood | each mood opens the same kind of generated mix; More opens the full mood list |

### Suggested for You
| Listener | What's suggested | Reason shown |
|---|---|---|
| Listens here | the catalogue's radios of their most-played recent songs, songs not played here yet, ranked by REPLAY Intelligence | "Because you play {artist}" |
| Likes, but little history (including an imported library) | the same, from liked songs | "Because you liked {song}" |
| Imported playlists only | the same, from the songs in their playlists | "Like the songs in your playlists" |
| Brand new | the catalogue's own song picks from its home feed | the catalogue shelf's name (e.g. "Quick picks") |

- Disliked songs and artists are left out.
- At most 2 songs per artist.
- Cached for 2 hours.
- If loading fails, the section says so and offers Try again.

### AI playlists: what "AI" means here (no fake song lists)
`ReplayMixes` has a new `MixKind.Query`:
1. It uses the catalogue's mood or genre category of that name when there is one.
2. Otherwise, it uses the top catalogue playlists matching the words (featured first, then community).
3. REPLAY Intelligence ranks the songs toward the listener's taste, spreads the artists, and drops anything disliked.
4. No match means no mix: the mix page says so.

The section says this in plain words. There's no language model: "Custom AI Playlist" turns your words into this
search-and-rank.

## Look and lighting
- **Top light:** the header is lit by a soft radial light in the accent (REPLAY peach, blended a third of the way
  toward the playing song's colour over 400 ms), plus a faint warm light on the left. It scrolls away with the header.
- **Cards:**
  - every song card sits on a faint pool of light, which brightens on the song that's playing;
  - a 1 dp highlight edge on the artwork;
  - covers keep their square proportions, so nothing is cropped;
  - covers fade in once decoded.
- **Distinct cards per section:** square song and album covers; wide editorial Made for You cards (label, title,
  covers, play); landscape mix tiles; warm-edged AI pills; coloured mood tiles.
- **No effects that cost every frame:** no blur, no glow loops, no neon outlines.
- **Not in the build:** the reference concept's illustrated hero (the listener at the window) is artwork the app
  doesn't have. The header uses light instead of a made-up image.

## Motion
- Each section rises in (fade and 24 dp, 460 ms) **once**, the first time it appears. It's remembered across
  scrolling and rotation.
- Cards press in under the finger with a spring.
- Play turns to pause, with a scale and fade, on the card whose song is playing. Tapping the playing song pauses it.
- Covers crossfade in (220 ms).
- Motion follows the existing `ReplayMotion`:
  - **Reduced** (Battery Saver, phone warm): fades only, shorter;
  - **Minimal** (phone hot, or animations off in Android): content simply appears.
- The mini-player, the bottom navigation and theme switching are unchanged.

## Performance work (by design; not measured, see below)
- **No loops:** nothing animates while the page is still. Section entries run once, and placeholders are static
  shapes, not shimmers.
- **Paused in the background:** state is collected with `collectAsStateWithLifecycle`, so nothing updates while the
  app is backgrounded.
- **Lazy, keyed lists:** the vertical list and every carousel use stable keys and `contentType`, so rows reuse
  layouts. The mood grid is lazy.
- **Images:** Coil decodes off the main thread, sized to each slot. Requests are remembered per URL, so scrolling
  doesn't rebuild them. Artwork loads only for cards on screen.
- **Network:**
  - every section loads on its own, top first, so a slow call never blocks the page;
  - the catalogue home feed (30 min) and new releases (6 h) are cached and shared by the home and REPLAY
    Intelligence;
  - mixes keep their existing 2 or 6 h cache;
  - catalogue mixes in Your Mixes and AI Playlists are made only when opened, not all at once on the home.
- **Drawing:** gradients are built once per size (`drawWithCache`), and there's no per-frame colour extraction (the
  accent comes from the existing `LocalArtworkColor`).
- **Insets:** the list's bottom padding comes from `LocalPlayerAwareWindowInsets`, so the mini-player and
  navigation never cover the last section.
- **Screen sizes:** no width or height is fixed to the screenshot. Rows scroll sideways, text ellipsises, and sizes
  are in dp and sp, so font scaling applies.

## Four-screen review
The page is one continuous list, in the order above:
1. **First screen:** header, search, shortcuts, Suggested for You.
2. **Discovery:** Recently Played, New Releases, Made for You.
3. **Personalisation:** Your Mixes, AI Playlists, Browse by Mood.
4. **Your library:** Your Playlists, Blend, more from the catalogue.

**Not done:** I couldn't capture these four screens. There's no emulator system image on this PC and no authorised
test phone, so the redesign has been compiled but not seen running.

## Measurements
**None.** Startup time, frame jank, memory, CPU, GPU and battery all need the app running on a device or emulator.
No figures are given, and none were estimated as if measured.

## Files
- **`etc/home/ReplayHome.kt`** (rewritten):
  - the view model, with independent section loads;
  - `CatalogCache`;
  - every section and card.
- **`etc/intel/ReplayMixes.kt`:**
  - `MixKind.Query` (AI and mood playlists);
  - `suggestions()` with reasons;
  - the shared `rankForTaste()`.
- **`res/values/etc_strings.xml`:** 69 new strings.

## Tests
- Compile: `build-output/replay9-home-compile-1.log`.
- Unit tests (the run before the home changes): 462, 460 passing; the 2 failures are the inherited Crossmix and AGSL
  tests.
- The home itself has no automated UI tests.

## Remaining
- **Seen nowhere yet:** the home on a device or emulator, the four-screen review, and every performance measurement.
- **No taste picker:** there's no "pick some artists" step in setup yet, so a brand-new listener's suggestions come
  from the catalogue's own picks. Adding one would let REPLAY Intelligence start from those artists.
- **Content depends on the catalogue:** AI playlists (Phonk, Punjabi and so on) depend on what it holds for those
  words in the listener's region. When nothing matches, the mix page says so instead of showing a fake list.
- **Albums and Artists shortcuts** open the Library, since there's no direct route to its tabs.

## Motion and interaction upgrade (second pass)
Everything above is kept: the same sections, content, cards, layout, mini-player and navigation.

| What | How |
|---|---|
| **Opening sequence** | atmosphere, then wordmark, then avatar (from 80% scale), greeting and name, search (from 96%), the six shortcuts one by one, then Suggested for You; 1.3 s, played once per visit (not again on coming back from a playlist); one `Animatable` read in the draw phase |
| **Living background** | `HomeAtmosphere`: three soft pools of light (the song's accent, its palette's second colour, REPLAY's warmth) drifting on slow paths, a cycle every 24 s. Circles, not full-screen washes; its own layer; colours ease when the song changes |
| **Greeting** | the greeting and the name crossfade when they change; the small sound mark's bars rise once with the greeting, then rest (nothing loops) |
| **Shortcuts** | the icon pops and the edge takes the accent while pressed; counts roll to new values |
| **Carousels** | Suggested for You, Recently Played and New Releases snap to cards (`rememberSnapFlingBehavior`); artwork drifts against the scroll inside its frame (parallax, enlarged 10% so no edge shows), read in `graphicsLayer`, so scrolling recomposes nothing |
| **Song cards** | a heart (top right) likes or unlikes the song as the song menu does (the song joins the library, YouTube Music likes sync), popping as it fills; only that heart changes, the page never reloads; the playing song's card shows three small bars that move only while it plays |
| **Playback state** | play turns to pause with a scale and fade; the card's light and edge brighten on the playing song (existing) |
| **Section reveals** | unchanged: each section rises in once, never again on scrolling back |
| **Mini-player** | not changed: it already crossfades artwork between songs, swaps play and pause with a scale and fade, bounces on press and morphs in and out of Now Playing. Rewriting the core player would put playback at risk |

### Performance impact (by design; not measured on a device)
- **Drifting light:** while the home is in front, about three radial-gradient circles per frame, in their own layer.
  Paused in the background or when covered, slowed on Battery Saver or heat, still under minimal motion.
- **Now-playing bars:** animate only on the playing card while playing.
- **Parallax:** a draw-phase translation per visible card; no recomposition.
- **Likes:** one database write; the hearts follow the liked-songs flow.
- **Measure on a device:** home scroll frame times with every section loaded.

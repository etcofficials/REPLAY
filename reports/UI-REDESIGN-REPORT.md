# Search, Settings, Profile and Now Playing redesign

14 Dec 2026. Source changes only. **No APK was built or replaced**, and nothing was published.

## Shared: the botanical kit (`etc/art/Botanical.kt`)
- **Leaves are vectors, not pictures:** a ginkgo fan (Search), a broad houseplant leaf (Settings) and a maple leaf
  (Profile). They're sharp at any density and cost no image memory.
- **`LeafCluster`:** each leaf sways from its stem on its own phase, with a small float.
  - The sway clock runs **only while the page is resumed**: it stops when another page covers it or the app is in
    the background.
  - It's half as fast on Battery Saver or a warm phone, and **off** under minimal motion (hot phone, or Android's
    animations off).
  - Leaves draw in their own layer, so the sway redraws only that canvas, and they never take touches.
- **`OrganicBackdrop` and `edgeSweep`:** curved bands, pools of light and thin edge lines, all drawn once per size and
  never animated.

## Search
- **Landing page** (`ui/screens/search/SearchLanding.kt`), following the first reference:
  - REPLAY wordmark with the avatar (opens Profile);
  - large "Search" with the green bar, and the subtitle;
  - deep emerald organic backdrop with green light, and ginkgo leaves at the top right (they sway, and fade as the
    page scrolls);
  - the large pill field with its search icon, placeholder and **microphone** (Android's speech recogniser; it says
    so when a phone has none);
  - **Explore by Mood:** Chill, Focus, Commute first;
  - **Explore by Genre:** Devotional, Metal, Country & Americana, Haryanvi, Dance & Electronic first, two rows, with
    **More Genres** opening every genre in place;
  - **Moods & Moments:** Late Night, Romantic Evening, Rainy Day, Morning Calm, Road Trip, Study Session, Weekend,
    Nostalgic Moments, as taller cards.
- **Card artwork is real:** mood and genre cards are the catalogue's own categories with covers from their own
  playlists. A moment's cover is the catalogue's first playlist for it, and the moment opens REPLAY Intelligence's mix.
  No static images are bundled.
- **Opening:** one staggered sequence, played once per visit: background, leaves, wordmark, heading, field (from 96%
  scale), moods, genres, moments.
- **Typing:** tapping the field crossfades the large field into the compact top bar for typing (recommended songs,
  history, suggestions, as before), with the keyboard up.
- **Colours:** the search pages now have their own emerald palette (`SearchColors`), whatever app theme is chosen.
  Filter chips fill with green as they're chosen (220 ms).
- **Results** (`OnlineSearchResult.kt`), following the third reference:
  - compact field with back, query and clear, plus the avatar (unchanged mechanics);
  - chips: All, Songs, Albums, Artists, Playlists and the new **Lyrics**;
  - the **Top Result** is rebuilt as a wide emerald card: artwork, title, details, a green play button, a curve of
    green light and a ginkgo sprig. This replaces the old blurred-artwork background;
  - song rows have larger artwork, REPLAY green on the playing song, and a **play/pause button** next to more options;
  - **Lyrics** (`LyricsSearch.kt`): songs whose lyrics contain the words, from LRCLIB's public search, each with the
    matching line. Tapping one searches for that song. Results are cached for the session.
  - switching filters keeps the search state; each filter's results are fetched once (the existing per-filter
    cache).

## Settings: its own page (`etc/settings/ReplaySettingsScreen.kt`)
- **The Settings tab now opens this page**, not the old mixed profile hub.
- **Header:** wordmark, avatar (opens Profile), large "Settings" and "Personalise your music experience."
- **Night workspace, drawn in vectors:** a window with a night sky, a crescent moon whose glow breathes with the leaf
  clock, a city line, a desk lamp's warm light, and houseplant leaves swaying.
- **Search:** searches every setting by name and keywords (the existing settings index), and opens the actual setting,
  highlighted.
- **Feature card:** REPLAY Blend. **REPLAY has no paid tier, so there's no "REPLAY+" card.**
- **Quick Controls:** Audio Lab, Playback, Downloads (storage and downloads settings), App Look (themes), each in its
  own colour.
- **Sections:**
  - **Streaming:** the data-saver switch (the real `DataSaverKey`); play on TV or another phone (the device sheet).
  - **Audio:** Audio Lab, Playback, Now Playing and lyrics.
  - **Appearance:** Themes, colours and layout, motion and performance.
  - **App Behaviour:** behaviour (background, startup, notifications), REPLAY Intelligence.
  - **Advanced:** storage and cache, playback diagnostics, modules, all settings (including developer options).
  - **Account and Privacy:** ETC Account (sync, deletion), privacy and security, connected services, import and
    export.
- **Every row opens its real page or switches its real preference.**
- **Motion:** staggered opening; each section rises in once.

## Profile: its own page (`etc/profile/ReplayProfileScreen.kt`)
- **Every avatar opens it:** Home, Search, Settings, and every page using the shared avatar helper
  (`rememberProfilePopupAnchor` now navigates to Profile).
- **Hero:** back, wordmark, a ••• menu (Settings, full listening history, copy ID); a large picture in a copper ring
  whose bright arc turns slowly; maple leaves drifting at the top right; copper edge lines on a midnight backdrop.
- **Identity:** username, REPLAY ID with copy, Edit Profile. The pencil changes the photo, with cropping.
- **Privacy:** birth date, age and location are **hidden unless the person turns "Show birth date and location on my
  profile" on**. They stay on the phone either way.
- **Username:** with an ETC Account, the username is the account's and can't be edited here.
- **Listening stats** from the play history, with **Weekly, Monthly and All Time**:
  - plays and hours, on a drawn dusk scene;
  - different songs and listening time;
  - liked songs and playlists (each opens its list);
  - most-played artists (the existing query);
  - a plays-per-day bar chart, shown once at least 3 days have plays.
  - An empty history shows an empty state, never invented numbers.
  - **Genres aren't shown:** the catalogue doesn't give a song's genre.
- **Blend and About Me:** both shown; About Me is editable and kept on the phone.
- **Opening:** the picture first (from 85% scale), then name and ID, then stats.

## Now Playing and lyrics (`etc/player/ReplayLyricsPage.kt`)
- **Artwork-derived theming:**
  - the player already worked out a palette from each cover, once per picture, cached;
  - the lyrics page now has its own **cinematic backdrop** made from it: the cover decoded at 40 px and stretched (a
    free blur, with no blur effect running), a dark veil, top and side light in the song's colours, a horizon ridge
    in its deep tone;
  - a blue cover gives a midnight page, an orange one an amber page, a dark one a darker page;
  - covers crossfade (700 ms) and colours ease (900 ms) when the song changes;
  - with no cover, REPLAY's dark base shows;
  - only the Now Playing environment changes. The app theme doesn't.
- **Word by word:**
  - lines with word timing from the lyrics source (enhanced LRC or TTML, parsed by the existing `LyricsUtils`) are
    sung word by word: sung words settle into the song's colour, the word being sung brightens, lifts 6% and glows
    softly, coming words stay quiet;
  - this recomposes only at word boundaries;
  - spaced scripts get spaces; scripts without spaces keep their pieces together.
- **Honest fallback:** a line with only line timing lights as a whole. A small chip says **WORD-SYNCED** or
  **LINE-SYNCED**. Unsynced lyrics go to Mochy's full lyrics page, as before. Timing is never invented.
- **Line hierarchy:** the active line is large and lit; others dim with distance. Lines 2 or more away go softly out
  of focus (Android 12+, full motion only).
- **Scrolling:** auto-follow is unchanged; dragging pauses it for 4 s; the side control steps or returns to the line
  being sung.
- **Waveform:** it's the existing real spectrum from the audio path, which shows the song's shape instead whenever
  there's no live sound. Now it runs in the song's colours across its width, with a faint reflection.
- **Not redesigned:** the controls, queue, equalizer and details, apart from the colours they take from the song.

## Compile and tests
See the final QA report. These screens have been compiled but not seen running: no emulator image or authorised test
phone was available, so nothing on them has been measured.

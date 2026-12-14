# REPLAY recommendations: final report (1.3.0-beta)

14 Dec 2026. Measured on an OPPO CPH2179 (Android 10) with a test build of this code, plus unit tests.

## Root causes found

1. **The music source wasn't ready yet.**
   - On a cold start, Home asked the catalogue for suggestions and new releases before the bundled catalogue pack
     (`mochy-essentials` 1.0.3) had loaded.
   - Every request failed with `NoBackendInstalledException`, as the device log shows.
   - That explains why it was intermittent, why Search (loaded later) worked, and why Try again sometimes helped.
2. **New listeners had one source only.**
   - Suggested for You for someone with no history used only the first song shelf of the catalogue's home feed.
     When that was empty or not ready, the row failed.
3. **Everything was blamed on the connection.** Every failure said "check your connection".
4. **The catalogue source itself had data.** YouTube Music answered `FEmusic_new_releases_albums` with 280 album
   entries (checked directly from the PC), so the empty New Releases came from the loading race, not from the source.

## Fixes

- **Catalogue start-up wait** (`CatalogBackend.awaitStartupModule`): in the first minute after launch, a catalogue
  request waits up to 15 s for the pack instead of failing.
- **Two-pool engine** (`ReplayMixes.suggestionsResult`, `blendSuggestions`):
  - **Personal** (history, likes or playlists): the catalogue's radio of the songs played most in 30 days, else of
    liked songs, else of playlist songs. Already-played songs are excluded. It is ranked by REPLAY Intelligence's
    taste model, and each suggestion carries its reason ("Because you play …").
  - **Discovery** (works with zero history), in order until there are enough:
    - the catalogue's home-feed song shelves;
    - its TRENDING and TOP charts (when it provides them);
    - one playlist from each of three moods or genres that rotate daily.
    Already-played and disliked songs are excluded, ranked toward taste when there is one.
  - **Blend:** 3 personal to 2 discovery, each song once, at most 2 per artist, 24 songs. Cached for 2 h; Try again
    refreshes.
- **Honest errors:** no connection, a music-source error or nothing to show (`problemOf`).
- **New Releases:** five real sources in turn:
  1. new-albums list;
  2. Explore;
  3. the new-releases page via the generic browser;
  4. the new-releases chart;
  5. a new-release shelf on the home feed.

  If none has any, a clearly labelled "Trending songs instead" row appears when the charts provide songs. Old songs
  are never called new.
- **Mix pages:** the self-deadlock fixed earlier (`SingleFlight`), a 45 s limit, and Try again.

## Results on the device (new account "never": 0 plays, 0 likes, 0 playlists)

| Check | Result |
|---|---|
| Suggested for You, new account | **24 real songs**: 20 from the home feed, 30 from mood and genre playlists, blended (`suggestions: 0 personal + 49 discovery -> 24`). Charts gave 0: this pack doesn't supply charts. |
| New Releases | Real albums ("Sheru Bhai Trance", "Narayan Mil Jayega", "DISCLAIMER", "Alfaaz", GTA VI album, …) |
| New Releases See All | Opens a grid; scrolled 4 screens, no crash |
| Chill Mix | Opened in 9 s with real songs (Lord Huron, Hozier, Holly Humberstone …); Play started playback |
| Played songs | Playable (media session state 3, position advancing) |

**Existing-user personalisation:**
- The personal pool code path is covered by unit tests (blend ratio, artist cap, no repeats).
- It uses the radio of the user's own top songs.
- It wasn't exercised end to end on the device, because the test account has no history yet. After the songs
  played during testing, it now has a little.

## Tests

`RecommendationTest` covers:
- a full row from discovery alone;
- the 3:2 mix;
- discovery filling in;
- the artist cap;
- no duplicates;
- the real reason for each failure.

`HomeBugfixTest` covers the new-release source order and the reasons.

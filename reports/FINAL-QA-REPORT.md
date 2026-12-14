# REPLAY final QA report (1.3.0-beta)

14 Dec 2026. Every result comes from a test, a log or a screenshot. The 1.1.0 version is in git history.

## Automated tests

**Full JVM unit test run** (`:app:testArm64FossDebugUnitTest`, `build-output/replay17-unit-tests.log`): 503 tests.
- The 2 inherited failures, unchanged since the fork: `CrossmixTest` and `AgslTranspilerTest`.
- 2 failures caused by this round's changes, both fixed and re-run:
  - `ListenTogetherTest` needed the real `org.json` in JVM tests;
  - `ListenBrainzClientTest`: `CatalogBackend` read Android's `SystemClock` on load, now `System.nanoTime`.

**Re-run after the fixes** (`build-output/replay19-recheck.log`): all `etc.*`, `discord.*` and
`ListenBrainzClientTest` classes, **73 tests, 0 failures**:
- `RecommendationTest` 6, `HomeBugfixTest` 11 (includes the tab-navigation scan), `LyricsSyncTest` 3;
- `ListenTogetherTest` 16, `UsernameRulesTest` 5, `DiscordOAuthTransactionsTest` 18, among others.

**Live backend** (real Supabase, throwaway accounts deleted afterwards):
- `test_listen_live.py`: 44/44;
- `test_listen_realtime_live.py`: 11/11.

**Not run:**
- Lint: the earlier attempt didn't finish for lack of memory.
- Instrumented and UI tests: none exist in the project.

## On the OPPO CPH2179 (Android 10), test build of this code

| Area | Result |
|---|---|
| Suggested for You, new account (0 history, likes or playlists) | 24 real songs (home feed and mood/genre playlists); playable |
| New Releases | Real albums once the pack loads; a start-up wait added for the cold-start race (confirm on the final build) |
| New Releases See All | Grid opens; 4 screens scrolled; no crash |
| Chill Mix | Opens in 9 s with real songs; Play plays |
| Home search bar → Home tab | Fixed: returns to Home (it stayed on Search before) |
| Profile → Settings → Home | Settings opens; Home now returns to Home (Profile closes first; confirm on the final build) |
| Lyrics | Line-synced lyrics follow the song (lit line at 1:33 and 1:45); a seek to 4:00 moved them within 2 s |
| Discord presence | Seen in Discord earlier (Listening to REPLAY, song, artist, cover, elapsed time) |
| Listen Together, guest | Join, play, pause (0.44 s), resume and seek (0.35 s), track change, Wi-Fi drop and recovery (14 s), host ends, wrong code. All pass. "Ended" screen delay fixed after the test |
| Home idle CPU and frames | ~100% → ~15% of one core; 67 → 8 frames/s |

**Not tested on a device:**
- Registration, sign-in and cloud sync this round (unchanged code; covered by the earlier 42/42 live auth test).
- An existing account with a long history.
- Listen Together as host on the phone, and the Discord "Listen with me" button seen from another account.
- Android App Links.
- Battery drain: the phone was charging throughout.
- Windows.

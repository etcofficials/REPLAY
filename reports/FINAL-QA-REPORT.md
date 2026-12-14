# REPLAY final QA report

14 Dec 2026. Covers everything requested up to the final build. Every result here comes from a test, a log or a
command in this repository. **No phone or emulator was used**, so nothing has been seen running on a device.

## Automated tests
| Suite | Result | Log |
|---|---|---|
| Android unit tests (debug variant, all modules' app tests) | **460 / 462 passed** | `build-output/replay10-unit-tests.log` |
| New: Discord OAuth transactions (13), username rules incl. app/server reserved-list parity (5) | all passed | same |
| Live: ETC Account + REPLAY Cloud (RLS, sync, account functions) | **72 / 72** | `build-output/replay10-test_supabase_live.log` |
| Live: sign-up / sign-in / recovery / reserved / duplicate / session / sign-out | **42 / 42** | `build-output/replay10-test_auth_flow_live.log` |
| Live: REPLAY Blend | **51 / 51** | `build-output/replay10-test_blend_live.log` |
| Kotlin compile of every changed screen | no errors | `replay9-compile-1.log`, `replay9-home-compile-2.log`, `replay9-ui-compile-1.log` |

### The two failing unit tests
| Test | Classification | Detail |
|---|---|---|
| `CrossmixTest`: everyday picks only, and blends stay short | **existing unrelated failure** | inherited Mochy test and code disagree on blend length; it failed in every run before these changes |
| `AgslTranspilerTest`: boxBlurPixels … | **existing unrelated failure** | inherited test input issue in Mochy's shader transpiler; unchanged code |

No new regression was found by the automated tests.

### Not run
- **Instrumented (on-device) UI, database and playback tests:** these need a device or emulator. None was
  available.
- **Lint:** not re-run in this pass. It needs about 6 GB of heap; the last full run was in phase 7.

## Feature verification
| Area | Status | How it was verified |
|---|---|---|
| Registration with username and password together, confirm, rules, reserved and taken names | **verified on the backend; app compiled** | live tests and code; setup screens not seen on a device |
| Sign-in for existing users, wrong password, unknown user, recovery codes, session refresh, sign-out | **verified on the backend** | live tests |
| REPLAY ID stability (same ID on every sign-in, kept through recovery) | **verified** | live tests |
| Existing accounts without passwords | none exist (0 users) | database query |
| Discord: redirect URI | matches the portal value you registered | code and your confirmation |
| Discord: PKCE, state, expiry, duplicates, process recreation | **unit-tested** | 13 tests |
| Discord: full linking, Rich Presence, reconnection | **NOT verified** | needs your phone and Discord login |
| Cloud sync, RLS | **verified on the backend** | live tests |
| Home: suggestions, new releases, mixes, AI playlists, moods | compiled; data paths reviewed | not seen running; AI mixes depend on what the catalogue holds |
| Search: landing page, leaves, opening animation, mic, Lyrics filter, results | compiled | not seen running |
| Settings and Profile as separate pages; avatar opens Profile | compiled; navigation wired | not seen running |
| Profile stats (real history), editing, privacy switch | compiled | not seen running |
| Now Playing: artwork backdrop, word-by-word lyrics, line fallback, sync chip | compiled | not seen running |
| Library, migration, playback engine | unchanged in this pass; unit tests still pass | — |

## Branding check
- **App name:** REPLAY; package `com.etclabs.replay`.
- **Remaining "Mochy" text:**
  - GPL attribution ("built on Mochy Music by realidkroo") in About and the Terms; it must stay;
  - Mochy's module store, which is genuinely Mochy's Discord-based store;
  - "Support Mochy's developer" links on the About screens.
- **The donation pop-up:** compiled in, but nothing calls it.

## Release gate
| Gate | Result |
|---|---|
| Critical authentication defect | none known (backend fully tested) |
| Critical playback defect | none known; the playback engine is unchanged; not tested on a device |
| Security defect | none found (see the security report) |
| Data integrity defect | none known; migration and sync tests pass |
| Navigation defect | none known; not tested on a device |
| **Decision** | **proceed with the final build, with the limits above stated plainly** |

## Still needed before calling this release verified
1. Install `REPLAY-final.apk` on an authorised test phone (not the A36) and go through:
   - setup (Create account, Sign in, Local);
   - Home, Search, Settings and Profile;
   - Now Playing and lyrics;
   - Discord linking and status.
2. Take the device measurements listed in the performance report.
3. Configure a release signing key for a store release.

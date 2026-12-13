# REPLAY test report

13 Dec 2026, phase 6.

Every result below comes from a log in `build-output/`. Each test is labelled by where it ran:

| Kind | Meaning |
|---|---|
| **Automated** | ran on the build PC |
| **Emulator** | ran on an Android emulator. **None:** no emulator system image or SDK command-line tools are installed, and setting them up means multi-GB downloads. |
| **Physical** | watched on a real phone. **None:** no test phone has been authorised. A phone was attached over USB during the session; it wasn't used, and adb was stopped as soon as it was seen. |

## Automated results

| Test | Result | Log |
|---|---|---|
| Kotlin compile, FAST variant (`compileArm64FossFastKotlin`), all phase 6 code | **passed** after fixes: 11 missing-string errors (strings added mid-compile) and 1 wrong import | `replay6-compile-2.log` … `replay6-compile-4.log` |
| Unit tests, debug variant (`testArm64FossDebugUnitTest`) | **447 run, 443 passed, 4 failed** | `replay6-unit-tests.log` |
| · REPLAY: `IntelligenceScenarioTest` (scenarios A–F plus 4 more) | **10/10 passed** | same |
| · REPLAY: `UsernameRulesTest` | **3/3 passed** | same |
| · Mochy's own tests | 430/434 passed; the 4 failures are below | same |
| Merge SQL (`tools/etc/test_library_merge_sql.py`): the statements `LibraryMerge.kt` runs, in sqlite3 | **17/17 passed** | `replay6-merge-sql-test.log` |
| Edge Functions parse as TypeScript (Node 24 type stripping plus `--check`), 5 files | **5/5 passed** | `replay6-edge-syntax.log` |
| Username rules match across app, Edge Functions and database (rules and 19 reserved names) | **matched**, checked by reading the three | — |
| Lint, FAST variant (`lintArm64FossFast`) | **not run**: two attempts stopped by Claude Code for low system memory | `replay6-lint.log`, `replay-fast-build-7.log` |
| FAST APK build and contents check (package, label, signature, not debuggable, baseline profile, phase 6 classes, legal texts) | **passed** ([BUILD-REPORT.md](BUILD-REPORT.md)) | `replay-fast-build-8.log` |

### The 4 failing tests

All four are in Mochy's own code, which REPLAY hasn't changed (`git diff upstream/main` shows no change to their source
or test files). They look inherited from Mochy 10.2.1, but upstream's suite hasn't been run here to confirm it.

| Test | Failure | Why it's most likely upstream |
|---|---|---|
| `ModuleSecurityTest.safeModuleRoutesBlocksSensitiveAndAllowsSafeRoutes` | expects `youtube_login` to be a sensitive route | Mochy's list has `login`, not `youtube_login`. REPLAY's only change in that file is the player-style setting. |
| `CrossmixTest` "everyday picks only, and blends stay short" | a filter-sweep blend lasts 9.6 s | `crossmix/` is unchanged |
| `SkinParserTest` "custom queue cards, …" | expected 20, got 99 | `modules/skin/` is unchanged |
| `AgslTranspilerTest` "boxBlurPixels …" | blur centre equals neighbour | the AGSL transpiler is unchanged |

None of them is in a part REPLAY uses differently from Mochy.

## Defects found and fixed in this phase (by review, compile or test)

| Defect | Fix |
|---|---|
| The REPLAY ID was regenerated when setup was re-run | it's written once and kept |
| Track analysis read from disk on the main thread during autoplay reranking | memory-only lookup |
| Recovery used a wrong admin sign-out call | `etc_end_sessions` RPC |
| The Daylist had a placeholder energy value that was always empty | named only by the part of day |
| The `when` over home styles wasn't exhaustive after REPLAY Home was added | REPLAY branches added |
| The lyrics page never noticed hand scrolling: its drag detector sat outside the list's own scrolling | uses the list's drag interactions |
| The lyrics page ignored the song's lyrics offset | applies it, as Mochy's lyrics page does |
| Library counts went stale after returning from a list | recounted each time the page is shown |
| The Profile accent jumped on song change | animated over 400 ms |
| A missing calendar icon and a wrong photo-cropper package on the Profile page | icon added; import fixed |

## What these tests don't cover

Anything that needs a running app: how screens look against the references, gestures, real autoplay sessions,
migration of a real Mochy export, accounts against a real Supabase project, Discord, battery, heat and frame times.
The checklist is in [PHYSICAL-DEVICE-TESTS.md](PHYSICAL-DEVICE-TESTS.md).

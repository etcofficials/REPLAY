# REPLAY migration report

13 Dec 2026, phase 6.

## What changed

Moving from Mochy (or an older REPLAY) used to be a page in first-run setup, and the import it used **replaced** the
library on the phone. Phase 6:
- moves it into **Settings, Import & Migration**;
- adds a **merge** that never replaces anything;
- keeps replace only as an explicit, confirmed choice, after a safety copy.

First-run setup no longer asks about migration. It goes Welcome → Terms & Privacy → profile → REPLAY ID card → app.

## Ways in

- Settings, **Import & Migration** (`etc_migration`): its settings category and the settings bubble.
- The Profile (settings) page: the **Import from Mochy** tile, which replaced Mochy's support tile.
- The Library: **Import Your Music** card, the migration button.

## How it works

1. The person exports from Mochy with Mochy's own backup export.
2. In REPLAY they pick the file. REPLAY checks it's a real export with a library inside (`MigrationViewModel.check`),
   then offers **Merge** (the default) or **Replace**.

### Merge (`etc/migration/LibraryMerge.kt`)

How it runs:
- Extracts the export's `library.db` into the app's cache.
- Attaches it to REPLAY's database (`ATTACH DATABASE`).
- Copies over what's missing, in **one transaction**, through the columns both libraries share. A different
  Mochy version with extra or missing columns still merges.

| What | Rule |
|---|---|
| Songs, artists, albums, playlists | rows not on the phone are added; rows already here are never overwritten |
| Song, album and artist credits | added only when both sides of the link exist |
| Likes | a song liked in the export becomes liked; the phone's own like date is kept if it has one |
| Library songs, saved albums, saved artists | taken from the export only when the phone has none |
| Playlist songs | appended after the playlist's existing songs, in the export's order, never twice |
| Listening history | added; the same song at the same timestamp counts as one play, so importing twice doesn't double it |

If one part can't be merged, it's skipped and named in the report, and the rest still comes over. Any failure before
the transaction completes changes nothing.

### Replace

- Only after a confirmation that explains it.
- REPLAY first saves the current library as `files/replay-safety/library-before-replace.zip` with Mochy's own
  exporter. If that copy can't be made, nothing is replaced.
- Then it runs Mochy's full import (settings included).
- **Put back my library from before the last replace** restores that copy.

### Report

After a merge or replace, the migration report shows what came in:
- songs, likes, saved albums and artists, playlists, playlist songs and plays;
- which app it came from (Mochy or REPLAY).

The counts are worked out from the database before and after, not estimated.

## Kurox legacy profile

Unchanged and preserved. The reserved profile (33 h 24 min from Mochy Music 8.5.2) is restored through ETC Account
with a one-time recovery code, of which only a bcrypt hash is stored on the server. The raw code isn't in the app,
the repository or its history. It needs the Supabase project; see [CONFIGURATION.md](../docs/etc/CONFIGURATION.md).

## Identity across migration and updates

The REPLAY ID is created once and never regenerated:
- not by re-running setup (fixed in this phase);
- not by an app update (the same DataStore is kept);
- not by a merge (the merge doesn't touch settings).

A full **replace** imports the old app's settings, which may hold its own profile number. Creating an ETC Account
keeps the phone's REPLAY ID when it's free.

## Tests

| Test | Kind | Result |
|---|---|---|
| Merge SQL, 17 checks: new rows added, nothing overwritten, likes and dates, library flags, saves, credits only with both sides, playlist append without duplicates, plays de-duplicated, importing twice adds nothing | automated, off-device: `tools/etc/test_library_merge_sql.py` runs the same statements as `LibraryMerge.kt` in sqlite3 on a cut-down schema | **17/17 passed** (`build-output/replay6-merge-sql-test.log`) |
| A real Mochy 8.5.2 export merged into REPLAY on a phone | physical device | **not done** (no test phone authorised) |
| Replace, then put the previous library back | physical device | **not done** |

Notes:
- Appended playlist songs keep their order, but their positions can have gaps (for example 0, 1, 3). Mochy sorts by
  position, so the order shown is right.
- `etc/migration/MochyMigrationPage.kt`, the old first-run page, is no longer shown anywhere. It's left in the source,
  unused.

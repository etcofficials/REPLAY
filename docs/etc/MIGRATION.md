# Moving from Mochy Music to ETC Music

## Can ETC Music update Mochy in place?

No, and it isn't something ETC Labs can change on its own.

Android only installs an APK as an update to an installed app when **both** the application id and the signing
certificate match. Mochy Music 8.x was `com.mochyy.mochymusic` (signed with a debug key); Mochy 10.x is
`com.mochy.mochymusic`, signed with realidkroo's own release key
(`app/keystore/release.keystore`, kept out of the public repository; `app/build.gradle.kts` reads its passwords from
the maintainer's machine or CI secrets). The key is private, and nothing in the repository, its README, AGENTS.md or
releases offers forks a signing, update or migration arrangement. So:

- an ETC Labs build can't legitimately use Mochy's identity and key, and ETC Music never claims to be a Mochy update;
- changing the label or package name isn't enough to make one app update the other;
- ETC Music uses its own id, `com.etclabs.etcmusic`, and installs **next to** Mochy. Both can stay installed.

If realidkroo ever offers an official hand-over (for example signing an ETC build, or a Mochy release that exports
directly to ETC Music), it can be added to the first-start screen without changing anything else.

Android's app sandbox also means ETC Music can't read Mochy's private database itself. Moving a library needs a file
the user exports from Mochy and picks in ETC Music.

## What Mochy already provides

Mochy has a complete export and import of its own, built for its own 8.x to 10.x app id change: the **transfer
archive** (`app/src/main/kotlin/com/mochyy/mochymusic/importer/transfer/`). ETC Music reads that same format, so no
new export format was needed.

- **Works from Mochy 8.5.x and 10.x.** Mochy 8.5.2 (`com.mochyy.mochymusic`, database version 47) writes the same
  `mochy-transfer` version 1 file as 10.x (database 48); ETC Music migrates a 47 database to 48 with Mochy's own
  `MIGRATION_47_48`. The first-start screen recognises either Mochy if it's installed.
- **Export in Mochy:** Settings, Storage, *Moving to a new phone? Take everything with you*, **Export user data**.
  It writes one `.zip`. A Mochy cloud backup `.zip` (Dropbox, OneDrive, Google Drive, WebDAV) is the same format
  without the downloaded songs.
- **Import in ETC Music:** the first-start screen, or later Settings, Storage, Import user data.

The zip holds a `manifest.json` (format `mochy-transfer` version 1, source app id and version, library database
version, counts), the library database (`mochy.db`), media3's download index, the settings as typed JSON, a set of
app preference files, module data and packs, and optionally the downloaded songs.

## The first-start screen

After the terms page, a new install shows **Welcome to ETC Music. Already using Mochy Music? Bring your music library
with you.** with two buttons:

- **Import Mochy Backup**: pick the `.zip`. If Mochy is installed on the phone, the screen also says so, explains
  where the export is in Mochy, and offers **Open Mochy to export**.
- **Continue Without Importing**: carries on with Mochy's normal setup (which still has "I've used Mochy or ETC
  Music" for a cloud backup).

No sign-in is needed for any of this. Code: `etc/migration/MochyMigrationPage.kt`, wired into
`ui/screens/setup/SetupWizardScreen.kt` as `Step.MochyMigration`.

## What happens during an import

| Requirement | How it's met |
|---|---|
| Never uninstall Mochy first | Different app id; Mochy keeps running |
| Never delete Mochy's data | Only the exported file is read; Mochy's own storage is never touched (Android wouldn't allow it anyway) |
| User picks the backup | Android's file picker |
| Validate it | The manifest must be first in the zip and say `mochy-transfer`; a newer format or a database version newer than ETC Music's is refused; an old database is accepted only if Room has a migration path for it (`TransferImporter.hasMigrationPath`); the library database must be present; free space is checked first |
| Unsupported versions | Clear messages: "comes from a newer version... update ETC Music first" or "too old... export again" |
| Keep metadata | The whole library database comes over as it is (songs, albums, artists, playlists, likes, history, play counts, lyrics offsets, edits) and Room migrates it; file paths inside are rewritten from Mochy's data folder to ETC Music's |
| No duplicates | On first start the ETC library is empty and the import becomes the library, so nothing can double. A later import from Settings, Storage, Import user data **replaces** the library, and says so first ("Replace your library?") |
| Report success and failures | After the restart that finishes the import, a one-time **report** lists what came over, counted from the imported library itself, and what didn't (`etc/migration/MigrationReport*.kt`) |
| Retry | A failed import returns to the screen with the reason; pick the file again |
| Never claim a complete migration that isn't | The report always lists what never travels, and counts what's missing |

## What isn't carried over (by Mochy's design, kept as is)

- **Sign-ins and API keys**: YouTube Music, Spotify, Discord, Last.fm, Libre.fm, ListenBrainz, Monochrome tokens,
  proxy passwords, translation keys (`TransferArchive.LoginKeys`). Sign in again in ETC Music.
- **The play queue** that was open, crash notes, caches.
- **Code modules** (`.zip` modules carrying their own code, which only run signed with the app's own key). Packs
  (`.mochypck`), looks and module data do come over.
- **Downloaded songs** when the zip is a cloud backup (the report counts how many to re-download).
- **Local music files** that aren't on the new phone (the report counts them; on the same phone they're re-linked
  through the media library).

## Merging into an existing library

The transfer format replaces a library rather than merging into one. That's safe on a fresh install, which is what the
first-start screen covers. To combine an existing ETC Music library with a Mochy export, either import the Mochy
export first and then let ETC Cloud merge the other device's library in (docs/etc/CLOUD.md), or use Mochy's CSV
playlist export and ETC Music's playlist CSV import, which adds playlists without replacing anything.

## Testing status

The import path is Mochy's own and unchanged apart from paths, wording and the report. The ETC Music screen and
report have been compiled but **not yet run on a device** with a real Mochy export; see [STATUS.md](STATUS.md).

# REPLAY Account and REPLAY Cloud

Both are optional. REPLAY plays music, keeps its library and works offline exactly the same without them.

```
REPLAY (Android)
  ├─ EtcAccount        Google sign-in through Supabase Auth, session sealed with the keystore
  ├─ EtcCloudSync      detect local changes → pull others' changes → push the outbox
  │    ├─ LocalLibrary  reads/writes Mochy's library tables (through Room's transactions)
  │    └─ SyncState     etc_sync.db: last synced state, outbox, cursors (separate from Mochy's database)
  └─ EtcCloudSyncWorker WorkManager, network-constrained, every 6 h + on start/leave/"Sync now"
          │  HTTPS, user's access token
          ▼
Supabase: Auth (Google provider) ── PostgREST + RLS ── PostgreSQL (etc_* tables)
                                └─ Edge Function delete-account (service role, server side only)
```

Code: `app/src/main/kotlin/com/mochyy/mochymusic/etc/` (`account/`, `cloud/`, `sync/`).
Backend: `supabase/migrations/20261212000000_etc_cloud.sql`, `supabase/functions/delete-account/index.ts`.

## REPLAY Account (sign-in)

- **Continue with Google** opens Supabase Auth's Google sign-in in the browser with OAuth 2.0 + PKCE. The person types
  their password into Google's page; REPLAY never sees it and ships no client secret.
- Google's answer goes to Supabase, which checks it server side and issues its own session. The app receives a
  one-time code at `replay-auth://callback` and swaps it, with the PKCE verifier, for the session.
- Every REPLAY Cloud request carries that access token. Supabase verifies it, and Row Level Security only lets a request
  touch rows whose `user_id` is that user. The app holds only the public anon key; the service-role key exists only
  inside the delete-account Edge Function.
- The session is sealed with `SecretVault` (Android Keystore) in `etc_account.xml`, which is excluded from Android
  backup and device transfer and never goes into a Mochy/ETC export.
- No Google Play Services or extra SDK is needed, so it works on the FOSS and F-Droid flavours too.

The account page (Settings, **REPLAY Account**) shows the name, email, picture and join date, and offers:

| Action | What it does |
|---|---|
| Sign out | Ends the session on this phone. Library and cloud copy stay; signing back in with the same account carries on. |
| Disconnect everywhere | Supabase global sign-out (every device's refresh token is revoked) and unlinks this phone from REPLAY Cloud. Cloud copy stays. |
| Delete my REPLAY Cloud data | `etc_delete_my_cloud_data()`: removes every cloud row for the user; account stays; sync turns off. |
| Delete REPLAY Account | Edge Function `delete-account`: verifies the caller's token, then deletes that user; every `etc_*` row cascades. Local library stays. |
| Sync with REPLAY Cloud (switch) | On/off at any time. |
| What REPLAY Cloud keeps | Plain-language list of what is and isn't uploaded. |

## What REPLAY Cloud keeps

| Data | Cloud table | Local source |
|---|---|---|
| Profile | `etc_profiles` (created by a trigger at first sign-in) | Supabase Auth user |
| Devices | `etc_devices` (id, model name, app version, last sync) | this phone |
| Playlists | `etc_playlists` | `playlist` |
| Playlist songs | `etc_playlist_tracks` (ordered, with song metadata) | `playlist_song_map` + `song` + `artist` |
| Liked songs | `etc_favorites` (with `liked_at`) | `song.liked`, `song.likedDate` |
| Saved albums | `etc_saved_albums` (with `saved_at`) | `album.bookmarkedAt` |
| Saved artists | `etc_saved_artists` (with `saved_at`) | `artist.bookmarkedAt` |
| Listening history | `etc_listening_history` (append-only, one row per play) | `event` |
| Recently played | view `etc_recently_played` (newest play per song) | derived |
| Settings | `etc_preferences` (one JSON document) | DataStore, minus every sign-in/key (`TransferArchive.LoginKeys`) |

Never uploaded: audio, downloads, streaming URLs, local music files (their ids are paths on one phone), the play
queue, and sign-ins or keys for any other service.

## How syncing works

1. **Detect** (works offline): the library is compared with `etc_sync.db`'s record of what was last in step. Only
   records whose identity changed are queued in the outbox: a playlist's name/description/songs and order, a like's
   time, a save's time. A new thumbnail alone isn't a change. Ten edits made offline collapse into one queued change.
2. **Pull**: for each table, rows with `server_updated_at` newer than the last pull (with five minutes of overlap so a
   late commit isn't missed; applying twice is harmless), 500 at a time.
3. **Push**: the outbox, oldest first. Playlists go through `etc_put_playlist()` so the playlist and all its songs
   change in one transaction. History goes up in batches with ids `<device>:<local event id>` so a retry never
   doubles a play; plays that came from other devices are never sent back.

**Incremental:** nothing is re-uploaded unless it changed, and pulls only fetch what changed since the last pull.
The very first sync sends the most recent 5,000 plays of history, not years of it at once.

**Offline and reconnecting:** the outbox lives in `etc_sync.db` and survives restarts. The worker only runs with a
network, so whatever was queued goes up when the phone is back online.

**Timestamps:** `liked_at`, `saved_at`, `played_at` and a playlist's `created_at` keep the original times. Each row
also has `updated_at` (when the user changed it) and `server_updated_at` (stamped by the server).

**Conflicts:** the newer edit wins, by the time the user made it. The server enforces this too: an update older than
the stored row is ignored (`etc_keep_newer` trigger, and the check in `etc_put_playlist`). When a playlist was changed
both on this phone and elsewhere and the other edit is newer, the other edit wins **and this phone's version is
kept as a copy** named "… (this phone's version)", unless the two have the same name and songs.

**Duplicates:** records are keyed by their ids, so the same song, album, artist or playlist can't double. A playlist
made separately on two phones with the same name and exactly the same songs is recognised and not added twice.

**No accidental deletion:**
- deletes in the cloud are tombstones (`deleted_at`), restorable for 30 days before `etc_purge_tombstones()` removes them;
- a record is only ever deleted in the cloud if it was in step before and then disappeared from this phone;
- if 10 or more items, and at least half of what was in step, disappear at once (a wiped library, a failed restore),
  the deletes are **held back** and the account page asks: *Bring them back from REPLAY Cloud* or *They're really gone*;
- a different account signing in on the phone starts from a clean slate, so one account's data never lands in another.

## First sign-in on a phone

- **Empty cloud:** "Back up your library?" uploads playlists, likes, saved albums and artists, recent history and
  settings, then keeps them in step.
- **Existing cloud library:** "Your REPLAY Cloud library" shows the counts and device count, and explains the merge before
  anything happens: cloud-only items are added here, phone-only items are added to the cloud, nothing is deleted on
  either side, and a playlist changed on both sides keeps this phone's version as a copy.
- Settings are uploaded but never applied automatically; **Use my REPLAY Cloud settings here** applies them on request.

## Signing in from the first start

The first page after the terms is **Welcome to REPLAY**: the REPLAY mark and wordmark, *Continue with Google*,
*Continue as guest*, and what REPLAY Cloud keeps. A guest gets everything (playback, library, playlists, likes,
settings), stored on the phone, and can sign in later from Settings, REPLAY Account. Signing in on that page goes
through the same browser sign-in. It then asks the same back-up or merge question as the account page, so nothing on
the phone is replaced. In a build without a Supabase project, the Google button is disabled and the page says sign-in
isn't set up.

**Why the browser and not Google's in-app sheet:** the REPLAY build ETC Labs ships is the FOSS flavour, which has no
Google Play services. Google's Credential Manager sign-in sheet needs Play services. Signing in through Google's own
page in the system browser, using Supabase's OAuth with PKCE, is the method Google supports for apps without it. It
never shows REPLAY a password, and the one-time code only works with a verifier that stays on the phone.

## Total listening time

The profile's all-time listening is every play recorded in REPLAY on the phone, plus plays synced from the account's
other phones. Sign-in now uploads the **whole** listening history, not just the most recent 5,000 plays. It goes up
500 plays a request, and its place is saved after each request. A claimed legacy total is added on top (see below).
The account page shows the total under *Listening*. The server can also answer for the whole account with
`etc_my_listening_total()`.

## Reserved legacy profiles (Kurox)

A legacy profile is a listening total someone had in Mochy before REPLAY, restored by hand on ETC Labs' authority.
The first and only one is **Kurox**: **33 h 24 min**, from Mochy Music 8.5.2, read from the profile screenshot ETC
Labs supplied. It is one verified total, and no plays, songs or dates are made up from it.

How it works (`supabase/migrations/20261213000000_replay_legacy_profiles.sql`, `etc/account/EtcLegacy.kt`,
`LegacyRestore.kt`):

1. Signed in, the person opens Settings, REPLAY Account, **Restore a legacy profile** and types the name.
2. The server says whether that name is reserved and still waiting (`legacy_profile_status`).
3. The person types the recovery code. The server checks it against a bcrypt hash (`claim_legacy_profile`).
4. On success, the profile is bound to that REPLAY Account for good. The hash is wiped, so the code can never work
   again. The total shows on the profile and the account page, and new listening in REPLAY adds to it
   (33 h 24 min plus 1 h of REPLAY listening shows 34 h 24 min).
5. Any phone signed in to the same account gets it back (`my_legacy_profile`). Signing out removes it from the phone,
   so other people using the phone never see it.

Protection, all on the server:
- No client can read either table.
- Each account gets 5 tries an hour.
- Per profile, across all accounts: 5 wrong codes lock it for an hour, doubling each time after that, and 20 lock it
  until ETC Labs resets it (`supabase/provision/reset_legacy_lock.sql`).
- One profile per account. Every try is recorded in `legacy_claim_attempts`.

Other people can't claim Kurox's profile by typing the name, because the code decides. Ordinary sign-up doesn't
change at all.

**The recovery code is not in the app, the APK, the repository or any file.** Only its hash goes to the database.
To provision Kurox once the Supabase project exists:

```
pip install bcrypt
set DATABASE_URL for this shell only (Supabase: Project Settings, Database, Connection string)
python supabase/provision/provision_legacy_profile.py --username Kurox --source-app "Mochy Music" ^
    --source-version 8.5.2 --listening 33h24m ^
    --evidence "Mochy Music 8.5.2 profile screenshot supplied to ETC Labs, total listening time 33 h 24 min"
```

It asks for the code twice without showing it, hashes it on your computer and sends only the hash. Use
`--print-sql` to get the statement to paste into the SQL editor instead of running `psql`. If the account that
claimed the profile is ever deleted, the profile is left unclaimed with no code. ETC Labs can then delete the row and
provision it again with a new code.

## Setting up the backend (ETC Labs, once)

1. Create a Supabase project.
2. Authentication, Providers, **Google**: enable it with a Google Cloud OAuth client of type *Web application*,
   whose authorised redirect URI is `https://<project>.supabase.co/auth/v1/callback`.
3. Authentication, URL Configuration, **Redirect URLs**: add `replay-auth://callback`.
4. Run the migrations: `supabase db push` (or paste `supabase/migrations/20261212000000_etc_cloud.sql`, then
   `20261213000000_replay_legacy_profiles.sql`, into the SQL editor).
5. Deploy the function: `supabase functions deploy delete-account`.
6. Optional: enable `pg_cron` and schedule `select public.etc_purge_tombstones()` daily.
7. Put `ETC_SUPABASE_URL` and the **anon** key `ETC_SUPABASE_ANON_KEY` in `local.properties` and build.

8. Provision the legacy profile (above).

Never put the service-role key in `local.properties`, the app, or git.

### What's missing right now

Nothing on the backend exists yet. Sign-in, sync and legacy restore all need:
- a Supabase project, with its URL and anon key in `local.properties`;
- a Google Cloud OAuth *Web application* client, entered in Supabase's Google provider;
- `replay-auth://callback` added to Supabase's redirect URLs;
- both migrations run, the `delete-account` function deployed, and Kurox provisioned.

None of these were invented. A build without them shows sign-in as not set up, and guest mode works.

## Testing status

Everything here compiles, but none of it has run against a live Supabase project yet: no project URL or keys exist
for this build, so a build without them shows "REPLAY Account isn't set up in this build". The test plan and results are
tracked in [STATUS.md](STATUS.md).

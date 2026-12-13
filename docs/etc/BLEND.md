# REPLAY Blend

A Blend mixes the music taste of two to ten REPLAY users into one shared playlist. Android and Windows use the same
backend (`supabase/migrations/20261216000000_etc_blend.sql` and its fixes), so a Blend made on one shows up on the
other for the same ETC Account.

## How it works

1. **Create** (`etc_blend_create`). The creator becomes the owner.
2. **Invite**, in either of two ways:
   - an **invite code** (`etc_blend_new_code`): 10 characters, valid 7 days, up to 10 uses. Shared as text or as
     `replay://blend/<CODE>`, which opens the invitation page in the Android app;
   - a **username invitation** (`etc_blend_invite`), which the invitee accepts or declines (`etc_blend_respond`).
3. **Join** (`etc_blend_preview` and then `etc_blend_join`). The invitee sees the Blend's name and members first, and
   only joins by choosing to.
4. **Share taste.** Each member's app uploads a short taste summary for that Blend (`etc_blend_taste`, their own row
   only).
5. **Generate** (`etc_blend_generate`). The server builds the playlist and the compatibility. It does nothing when
   nothing has changed; a manual refresh is allowed once a minute.
6. **Leave** (`etc_blend_leave`), or the owner **removes** someone (`etc_blend_remove`). Either way, that member's
   taste summary is deleted straight away. When the owner leaves, the longest-standing member becomes owner. When the
   last member leaves, the Blend is deleted.

The apps refresh a Blend:
- when it's opened (upload a changed taste summary, then generate only if something changed);
- during the background REPLAY Cloud sync run;
- with the manual Refresh button.

## Taste summary (both apps build exactly this)

```json
{
  "songs":   [ { "id": "videoId", "w": 0.0-1.0, "song": { "id", "title", "duration", "thumbnail_url", "album_id", "album_name", "explicit", "artists": [ { "id", "name" } ] } } ],
  "artists": [ { "key": "lowercase name", "name": "Name", "w": 0.0-1.0 } ],
  "skip":    [ "videoId", ... ]
}
```

- **songs:** up to 150, from the last 90 days of the member's own listening. Each weight is
  `ln(1 + plays) + 0.5 ln(1 + minutes listened) + 0.5 recency + 1 if liked`, scaled so the top song is 1.
  - A song played at least twice but mostly cut short (on average under 30% of its length) and not liked counts 30%.
  - Local files are never included.
- **artists:** up to 60. Each artist's weight is the sum of their songs' weights, scaled to 1. Artists the member
  told REPLAY not to recommend are left out.
- **skip:** up to 300. These are songs the member turned down ("not interested", or by a rejected artist). Blend
  never adds them.

Nothing about when, where or how often exactly anything was played leaves the phone or PC.

## The playlist

Songs are chosen by compatibility, not by taking turns:

| Reason | Rule | Score |
|---|---|---|
| `shared` | in the top songs of two or more members | 2 + sum of their weights |
| `shared_artist` | one member's song by an artist another member plays, which that other member doesn't have yet: a compatible discovery | 1 + song weight + the other member's artist weight |
| `pick` | a member's strong favourite (weight ≥ 0.5) with no overlap, only to fill | 0.35 × weight |

Limits:
- 50 songs at most.
- Per member: at most 6 discoveries, or 30 ÷ members if that's more. At most 4 picks, and 10 picks in all.
- Any song a member skipped is left out.
- The order spreads members and reasons through the list instead of in blocks.

## Compatibility

The score is a weighted overlap of the members' top artists and top songs:
- each overlap is the sum of the smaller weights ÷ the sum of the larger weights;
- the score is 70% artists and 30% songs, averaged over every pair of members;
- it's shown on a 0–100 scale as the square root, which lifts small overlaps without inventing any (0 stays 0;
  identical tastes give 100).

The apps also show the artist and song overlap percentages, the common artists and the number of shared favourites.
Both apps label it plainly: a rough guide to shared taste, not a measurement.

## Privacy and security

- RLS on every Blend table; every change goes through a SECURITY DEFINER function that checks membership itself.
- Members can read:
  - their Blend;
  - co-members' usernames and pictures;
  - the playlist (with each song's reason and which member it came from);
  - the common artists, the score and the activity log.
- Nobody can read another member's taste summary, not even within the same Blend. The playlist is computed on the
  server.
- Nobody can make themselves a member, edit the playlist, or change anyone else's taste summary.
- Live tests: `python -I tools/etc/test_blend_live.py` runs 51 checks against the real project, covering
  outsiders, non-owners, taste privacy, decline and accept, the playlist reasons, skipping, the refresh rules, leave
  and remove. Latest run: 51/51 (`build-output/replay8-blend-live-3.log`).

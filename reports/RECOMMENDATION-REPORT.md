# REPLAY Intelligence: recommendation report

13 Dec 2026, phase 6.

REPLAY Intelligence runs entirely on the phone, from the person's own listening history and feedback. It never
invents taste. A new listener with no history gets nothing personalised until there's something real to base it on.

## Where it is

| Part | File | What it does |
|---|---|---|
| Scoring and reranking (pure Kotlin, unit tested) | `etc/intel/IntelCore.kt` | scores candidates against the current session and reorders them |
| Session, feedback, settings, taste | `etc/intel/ReplayIntelligence.kt` (singleton) | tracks the listening session, stores feedback, builds the taste profile from history |
| Mixes | `etc/intel/ReplayMixes.kt` | Daylist, Super Mix, Mix 1, Mix 2, Romance, Calm & Relax, and mood mixes |
| Screens | `etc/intel/IntelScreens.kt` | REPLAY Intelligence settings, the mood picker, one mix, the feedback chips |
| Autoplay | `playback/MusicService.kt` | autoplay candidates go through `rerank`; new radios are seeded from what the person chose |

## The autoplay drift: cause and fix

**Cause.** Mochy refilled autoplay by starting a new radio from the *last autoplay song*. Each refill drifted one step
further from where the person started, which is how phonk ended up as romantic Punjabi.

**Fix.**
1. New radios are seeded from songs the person **chose** in this session (`seedFor`), not from songs autoplay picked
   on its own.
2. Every batch is reranked against the session before it's queued.

Each candidate gets a weighted score:

| Signal | Weight | What it measures |
|---|---|---|
| Same radio as a chosen song | 0.32 | the candidate came from a radio seeded by a song the person chose |
| Artist | 0.24 | an artist from this session |
| Link | 0.14 | how often the person played the two songs together, across separate sittings |
| Affinity | 0.14 | how much they've listened to it lately |
| Sound | 0.16 | measured energy and tempo match |

When a song hasn't been analysed, the sound weight is left out and the others are rescaled. Unknown never counts as
a match or a mismatch.

Penalties and boosts:
- An artist the person rejected: −0.4.
- A song played in the last 6 hours: up to −0.3.
- "More like this": +0.15.
- Disliked songs never appear.

**Continuity modes** (Settings, REPLAY Intelligence, Autoplay):
- **Strict:** only songs related to the session, and nothing with very different measured energy.
- **Balanced** (default): related songs, or a score of at least 0.3.
- **Discover:** anything above −0.2.

If two batches in a row come back empty, the five closest songs come through (Discover rules, never disliked ones), so autoplay never stops. Artists are spaced
out through the queue.

## Mixes

Mixes are built only from data that exists. Each one is hidden while there isn't enough history for it.

| Mix | Built from |
|---|---|
| Daylist | what the person plays at this time of day (morning, afternoon, evening, night), over the last 60 days. With fewer than 10 such songs, it falls back to the last 21 days' favourites. It's named only by the part of the day, never by an invented mood or energy. Time of day can be switched off in settings. |
| Super Mix | their most-played songs, plus radios from them, with no rejected songs and artists spaced out |
| Mix 1 (familiar) | their recent favourites |
| Mix 2 (discoveries) | songs from radios of their favourites that they've never played |
| Romance Daylist, Calm & Relax | the catalogue's own mood playlists, ranked by the person's affinity |
| Mood mixes | moods from the catalogue's Moods & Genres. Each one opens a mix ranked the same way. |

Any mix can be saved as a playlist.

## Feedback

| Control | Where | Effect |
|---|---|---|
| Like, dislike | player, menus (Mochy's own) | like feeds affinity; dislike removes the song from all REPLAY recommendations |
| Not interested / don't recommend this song | Up Next chips | goes to Mochy's NotRecommended list |
| Don't recommend this artist | Up Next chips | the artist is penalised everywhere (−0.4), and can be allowed again in settings |
| More like this | Up Next chips | the song becomes a session seed, and similar songs get +0.15 |
| Keep this mood | Up Next chips | holds the session's current direction |
| Change mood | Up Next chips | opens the mood picker |

## Privacy

Settings, REPLAY Intelligence lets the person:
- see what it uses;
- turn it off: autoplay then behaves as plain Mochy radio;
- reset all learned feedback and the taste profile.

None of it leaves the phone. REPLAY Cloud syncs the library, not the intelligence state.

## Test scenarios A–F

These are automated JVM tests in `app/src/test/.../etc/intel/IntelligenceScenarioTest.kt`. They test the scoring and
reranking in `IntelCore` on hand-built candidate lists. They do **not** test the live YouTube radio, which can't be
reproduced off a device.

| Test | Checks |
|---|---|
| A | a phonk session keeps to phonk and dark electronic |
| B | a romantic Punjabi session doesn't jump to aggressive electronic |
| C | in Strict mode, a calm session drops songs with measured high energy |
| D | a focus session follows the chosen focus artists |
| E | discovery allows variety, but never rejected or disliked songs |
| F | a new user with no history is ranked by nothing invented |
| extra | seeds come from the session's choices, not from autoplay picks |
| extra | repetition is penalised, and the same artist is spaced out |
| extra | affinity favours recent listening |
| extra | a link needs the two songs played together in separate sittings |

The results of the latest run are in [TEST-REPORT.md](TEST-REPORT.md).

## Still to check on a phone

Whether a real autoplay session stays on course. This needs real YouTube radios and real history: play 30–60 minutes
starting from phonk, then from romantic Punjabi, and note any song that feels out of place.

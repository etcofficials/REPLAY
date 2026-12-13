# REPLAY: tests that still need a physical phone

None of these has been done. They need an Android phone you've authorised for testing. Per your instructions:
- Use an **older test phone**, never the primary Galaxy A36, for stress, battery or heat tests.
- Install nothing until you've confirmed the test phone is connected and authorised.
- Don't uninstall Mochy, touch its data, clear app data, or reset the phone.

REPLAY (`com.etclabs.replay`) installs alongside Mochy and doesn't touch Mochy's data.

## First launch and identity

1. Fresh install, first launch. You should see Welcome → Terms & Privacy (switch between the two, then agree) →
   profile → REPLAY ID card → Home. There should be no migration page and no Essentials picker.
2. Username field:
   - too short, bad characters, a dot at either end, and a reserved name (`admin`) each show their own error;
   - a valid name enables Continue;
   - the live preview card shows `@username`.
3. Add a photo; the crop works. The REPLAY ID card shows the photo, the username and the 11-digit ID.
4. Kill the app and reopen it: setup doesn't come back. The REPLAY ID is the same on the Profile page.
5. Settings, re-run setup: the REPLAY ID **doesn't change**.
6. Install a newer REPLAY APK over this one: the REPLAY ID, username and library stay.
7. Legal re-acceptance: install a build with a higher terms version. Once setup is done, REPLAY asks to accept the new
   terms once.

## Screens (compare with the reference designs in `G:\ETC MUSIC`)

8. **Home:**
   - greeting, avatar (opens Profile), search, tiles (Liked, Playlists, History, Downloads);
   - mixes appear only once there's enough history.
9. **Profile:**
   - change the photo with the pencil; copy the REPLAY ID (a toast confirms);
   - Edit Profile (username, date of birth, location, About Me) saves and survives a restart;
   - the age is right; the stats match Mochy's stats page.
10. **Library:**
    - the counts match each list;
    - each card opens the right list; search opens Songs;
    - the sliders button opens the classic library page; Import Now opens import providers.
11. **Search:**
    - mood and genre tiles in three columns open their pages;
    - typing shows suggestions; results filters (songs, artists, videos, albums, playlists) switch results.
12. **Now Playing (REPLAY style):**
    - Lyrics tab: the lyrics page opens over the player; the sung line is lit and followed;
    - drag the lyrics: following pauses for 4 s; the side control steps, and the middle button returns to the sung line;
    - tapping a line seeks to it; back and the chevron return to Playing;
    - a song without synced lyrics shows "Open full lyrics".
13. **Up Next:** swipe up to expand; the feedback chips (More like this, Not interested, Don't recommend this artist,
    Keep this mood, Change mood) do what they say.
14. **Settings:** REPLAY Intelligence, Import & Migration, ETC Account, and Terms and Privacy all open. There's no
    donation, rating or support prompt anywhere, even after several days of use.

## Dynamic theming

15. Change songs with very different artwork. The REPLAY accents on Home, Profile, Library and lyrics shift gently
    (about 0.4 s); text stays readable.

## REPLAY Intelligence (needs real listening)

16. Start from a phonk song and let autoplay run 30–60 minutes. Note anything that clearly doesn't fit.
17. Repeat from a romantic Punjabi song, then a calm or lo-fi one.
18. Change the continuity mode to Strict, then Discover, and compare.
19. Choose "Don't recommend this artist": the artist shouldn't come back in autoplay or mixes.
20. Settings, REPLAY Intelligence, Reset: the mixes go back to not personalised. Turn it off: autoplay is plain radio.

## Migration

21. Export from Mochy (Mochy's own backup export; don't change anything in Mochy). Then, in REPLAY:
    - Import & Migration, **Add to my library**: the report counts match; nothing already in REPLAY changed;
    - import the same file again: nothing is added twice.
22. **Replace**, then **Put back my library from before the last replace**: the library is back as before.

## Accounts and Discord (only after ETC Labs sets up the services)

23. Create an ETC Account; save the recovery codes; sign out; sign in; then try a wrong password.
24. Recover with one code: it works once, then fails. Other sessions are signed out.
25. Sign in on a second phone: the username, REPLAY ID and cloud library come back.
26. Delete the account: you can't sign in again, and the server rows are gone.
27. Discord: sign in on Discord's page. Friends see "Listening to REPLAY" with the song; it clears on pause or stop.

## Performance, battery and heat (older test phone only)

28. Open the REPLAY player and play for 30 minutes; note the battery temperature (`adb shell dumpsys battery`) at 0,
    15 and 30 minutes.
29. Same with Battery Saver on: the backdrop and spectrum should move about half as often (motion level Reduced).
30. Frame times: `adb shell dumpsys gfxinfo com.etclabs.replay framestats` with the player open.
31. Android settings, "Remove animations": the REPLAY player's decorative motion rests; playback is unaffected.
32. Screen off for 30 minutes while playing: battery use similar to Mochy (Android battery usage screen).

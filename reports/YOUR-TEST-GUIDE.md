# REPLAY: your test guide

How to test the new FAST APK yourself. Install it from `G:\ETC-Music\build-output\REPLAY-fast.apk`.
- REPLAY installs **alongside Mochy** (`com.etclabs.replay`) and doesn't touch Mochy's data.
- If an older REPLAY is installed, installing over it keeps its data.

Please report anything that fails, with the step number, what you saw, and a screenshot where possible.

## 1. Registration and login (ETC Account)

1. Settings → **ETC Account** → **Create account**.
   - While typing the username, it should say whether it's free.
   - Try `admin`: it should be refused.
2. Create the account (password: 8 characters or more).
   - You get **8 recovery codes**. Save them somewhere safe; REPLAY never shows them again.
   - The page shows your username and your **REPLAY ID**, which should be the same ID as on your REPLAY ID card.
3. **Sign out**, then **Sign in** again with the same username and password.
4. Try a wrong password: it should say the username or password is wrong.
5. **Forgot your password?**: use one recovery code and set a new password. The same code shouldn't work a second time.
6. Kill the app and reopen it: you should still be signed in.

## 2. Persistent REPLAY identity

1. Note your REPLAY ID on the Profile page (tap the avatar on Home). The copy button should copy `USR#…`.
2. Kill and reopen the app. Then Settings → re-run setup. The ID **must stay the same**.
3. Install the next APK over this one later: the ID stays.

## 3. Cloud backup and restore

1. Signed in: ETC Account → turn on **REPLAY Cloud** → **Sync now**. "Last synced" should update.
2. Like a few songs, save an album and an artist, make a playlist with 3 songs, play a few songs.
3. **Sync now** again.
4. **Restore on another device** (or after clearing REPLAY's data on a spare phone; never on Mochy): install
   REPLAY, sign in with the same account, then Sync. The likes, saved albums and artists, the playlist (in the same
   order) and your history should come back, along with your username and REPLAY ID.
5. **Delete my REPLAY Cloud data** (on the account page): the cloud copy is erased; the music on your phone stays.

## 4. Playlist and likes sync between two phones

1. Phone A: add a song to the synced playlist and like a new song → Sync.
2. Phone B: Sync. Both changes should appear.
3. Unlike the song on B → Sync. Then Sync on A: it should be unliked there too.

## 5. Offline behaviour

1. Turn on airplane mode. REPLAY should keep playing downloaded and local music.
   - Home, Library and Profile should work.
   - Account features should say you're offline, with no crash.
2. While offline, like two songs.
3. Turn airplane mode off and wait, or tap Sync now: the two likes should reach the cloud. Check on the second
   phone, or check that the cloud summary count goes up.
4. Without any account (guest), everything except cloud features works with no internet.

## 6. Discord connection and Rich Presence

First, in the Discord Developer Portal → REPLAY → OAuth2:
- check that the Redirects list has `discord-1581739037344014497:/authorize/callback`;
- check that Public Client is on;
- check that the Social SDK is enabled.

Then:
1. Have the Discord app installed and signed in on the phone.
2. REPLAY → Settings → Integrations → **Discord** → log in. Discord's page opens; approve. The status should read
   **Connected**.
3. Play a song. From another Discord account or device, open your profile. It should show **Listening to …** with
   the song title, artist and artwork.
4. Pause: the status freezes, then clears after 10 minutes (or at once if "clear on pause" is on).
   - Resume: it comes back.
   - Skip: it changes to the new song.
   - Stop, or close REPLAY: it clears.
5. Turn airplane mode on for a minute, then off. The status should come back by itself.
6. Log out in REPLAY: the status clears.

If step 2 fails with an error page from Discord, the redirect or the Social SDK setting is the likely cause.

## 7. Playback and animations

- Play, pause, skip, seek and shuffle, and use the queue: swipe up on Up Next, reorder, and use the feedback chips.
- Lyrics tab: lines follow the song. Scrolling by hand pauses the following for about 4 seconds; tapping a line seeks.
- Change between songs with different artwork. The accent colours should shift gently, in under half a second.
- Android Settings → Accessibility → "Remove animations": the player's decorative motion should rest.

## 8. Battery, RAM, CPU and heat (only on a phone you choose for this)

- Play for 30 minutes with the REPLAY player open. Note the battery temperature and the battery percentage used.
  Repeat with the player closed (screen off).
- Battery Saver on: the player's background should visibly move more slowly, and playback should be unaffected.
- Android Settings → Battery → app usage: compare REPLAY with Mochy over similar listening.
- Developer options → "Profile GPU rendering" (bars) with the player open: occasional tall bars are normal; constant
  tall bars aren't.
- If the phone gets hot, note the time, what screen was open, and whether it was charging.

The detailed technical list is in [PHYSICAL-DEVICE-TESTS.md](PHYSICAL-DEVICE-TESTS.md).

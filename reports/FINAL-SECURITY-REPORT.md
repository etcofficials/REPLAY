# REPLAY security and privacy (1.3.0-beta)

14 Dec 2026. From the source, the live Supabase project and the built APK. No penetration test was done. The 1.1.0
version is in git history.

## Listen Together

- **Row level security on every table.**
  - Sessions and members are readable only by the host and joined guests.
  - Invitation hashes and rate-limit records aren't readable at all.
- **Writes only through `security definer` functions** that check the caller:
  - only the host changes settings, approves, removes, makes invitations and ends the session;
  - guests change playback only when the host allows it;
  - outsiders get "gone".
- **Invitations:**
  - 10 characters from a 32-letter alphabet (about 50 bits), made with `gen_random_bytes`;
  - stored only as SHA-256;
  - valid 60 minutes; revoked by a new invitation, by closing invitations, and on end.
- **Rate limits per account:** start 10/h, invitation 30/h, preview 60/h, join 20/h.
- **Joining only by the guest's own choice.** Preview never joins (verified live and on the device).
- **Privacy:**
  - previews and member lists show only usernames and pictures, never account ids (except to the host, for
    approve/remove), history, playlists or e-mail;
  - a guest waiting for approval sees nothing of the session (a bug found by the live test and fixed in
    `20261219000100`).
- **No audio leaves a phone:** each device plays from its own source.
- **Realtime:** the publishable key plus the user's own token; row level security filters changes (an outsider on
  the same channel received nothing, verified live).
- **The Discord button** appears only when hosting, the privacy switch is on, invitations are open and unexpired,
  music is playing, the song is shareable, and Discord's "show song" is on.

## Discord

- OAuth with PKCE as a public client; no secret in the app.
- `state` checked; tokens kept locally and never logged (log lines checked during testing).
- No user tokens or self-bot.
- The Social SDK binary isn't included in the app or the repo (licence; see FINAL-DISCORD-REPORT.md).

## APK checks

Done on the final APK and recorded in FINAL-RELEASE-REPORT.md: a secrets scan of the dex and resources, the
debuggable flag, and the signature.

## Known

- The APK is debug-signed (no release keystore).
- The `etcofficials.github.io` App Links file isn't published.

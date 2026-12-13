-- Explicit service_role grants for REPLAY's server-side objects (ETC Labs addition)
--
-- Newer Supabase projects no longer give the API roles automatic privileges on new objects in the public schema, so
-- the Edge Functions (which run as service_role, server-side only, never in the app) were refused:
-- "permission denied for function etc_username_available". service_role bypasses RLS by design; these grants only
-- give it the table and function privileges the account and deletion functions use. anon and authenticated keep
-- exactly the grants the earlier migrations gave them.

grant select, insert, update, delete on
  public.etc_profiles, public.etc_devices, public.etc_playlists, public.etc_playlist_tracks, public.etc_favorites,
  public.etc_saved_albums, public.etc_saved_artists, public.etc_listening_history, public.etc_preferences,
  public.etc_reserved_usernames, public.etc_recovery_codes, public.etc_auth_attempts,
  public.legacy_profiles, public.legacy_claim_attempts
to service_role;
grant select on public.etc_recently_played to service_role;
grant usage, select on all sequences in schema public to service_role;

grant execute on function
  public.etc_username_available(text),
  public.etc_replay_id_free(text),
  public.etc_set_recovery_codes(uuid, text[]),
  public.etc_use_recovery_code(uuid, text),
  public.etc_recent_failures(text, text, interval),
  public.etc_end_sessions(uuid)
to service_role;

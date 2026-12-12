-- ETC Cloud schema for ETC Music (ETC Labs). ETC Music is a fork of Mochy Music by realidkroo, GPL-3.0.
--
-- Holds only user-owned metadata: playlists and their track lists, liked songs, saved albums and artists,
-- listening history and app preferences. Never audio, never streaming URLs, never third-party sign-ins.
--
-- Every table is keyed by the signed-in user's id and guarded by Row Level Security, so a user can only ever
-- read or write their own rows. The Android app only holds the public anon key; it acts as the user through
-- the access token Supabase Auth issued after Google sign-in. The service-role key is used only by the
-- delete-account Edge Function, server side.
--
-- Sync model: the app writes with its own modification time in updated_at; the server stamps every write with
-- server_updated_at, which devices pull incrementally. A write older than the row already stored is ignored
-- (last writer wins by the user's own edit time). Deleting is soft: deleted_at marks a tombstone so other
-- devices learn about it, and the row stays restorable until it's purged after 30 days.

-- ---------------------------------------------------------------------------------------------------------
-- shared helpers

create or replace function public.etc_touch_server_time()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.server_updated_at := now();
  return new;
end;
$$;

-- keeps the newer edit when two devices write the same row, by the client's own edit time
create or replace function public.etc_keep_newer()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.updated_at < old.updated_at then
    return old;
  end if;
  new.server_updated_at := now();
  return new;
end;
$$;

-- ---------------------------------------------------------------------------------------------------------
-- profiles and devices (sync metadata)

create table if not exists public.etc_profiles (
  user_id uuid primary key references auth.users (id) on delete cascade,
  display_name text,
  avatar_url text,
  email text,
  cloud_sync_enabled boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.etc_devices (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  device_id text not null check (length(device_id) between 8 and 64),
  name text check (length(name) <= 120),
  platform text not null default 'android',
  app_version text,
  last_sync_at timestamptz,
  created_at timestamptz not null default now(),
  primary key (user_id, device_id)
);

-- a profile row appears the first time someone signs in
create or replace function public.etc_handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.etc_profiles (user_id, display_name, avatar_url, email)
  values (
    new.id,
    coalesce(new.raw_user_meta_data ->> 'full_name', new.raw_user_meta_data ->> 'name'),
    new.raw_user_meta_data ->> 'avatar_url',
    new.email
  )
  on conflict (user_id) do nothing;
  return new;
end;
$$;

drop trigger if exists etc_on_auth_user_created on auth.users;
create trigger etc_on_auth_user_created
  after insert on auth.users
  for each row execute function public.etc_handle_new_user();

-- ---------------------------------------------------------------------------------------------------------
-- library

create table if not exists public.etc_playlists (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  playlist_id text not null check (length(playlist_id) between 1 and 200),
  name text not null check (length(name) <= 500),
  description text check (length(description) <= 5000),
  thumbnail_url text check (length(thumbnail_url) <= 2000),
  browse_id text check (length(browse_id) <= 200),
  is_editable boolean not null default true,
  bookmarked_at timestamptz,
  created_at timestamptz,
  track_count integer not null default 0,
  updated_at timestamptz not null,
  server_updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  origin_device text,
  primary key (user_id, playlist_id)
);

create table if not exists public.etc_playlist_tracks (
  user_id uuid not null default auth.uid(),
  playlist_id text not null,
  position integer not null check (position >= 0),
  song_id text not null check (length(song_id) between 1 and 200),
  set_video_id text,
  -- title, artists [{id,name}], album_id, album_name, duration, thumbnail_url, explicit, is_video
  song jsonb not null default '{}'::jsonb check (pg_column_size(song) <= 16384),
  primary key (user_id, playlist_id, position),
  foreign key (user_id, playlist_id) references public.etc_playlists (user_id, playlist_id) on delete cascade
);

create table if not exists public.etc_favorites (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  song_id text not null check (length(song_id) between 1 and 200),
  song jsonb not null default '{}'::jsonb check (pg_column_size(song) <= 16384),
  liked_at timestamptz,
  updated_at timestamptz not null,
  server_updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (user_id, song_id)
);

create table if not exists public.etc_saved_albums (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  album_id text not null check (length(album_id) between 1 and 200),
  -- title, year, thumbnail_url, playlist_id, artists [{id,name}]
  album jsonb not null default '{}'::jsonb check (pg_column_size(album) <= 16384),
  saved_at timestamptz,
  updated_at timestamptz not null,
  server_updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (user_id, album_id)
);

create table if not exists public.etc_saved_artists (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  artist_id text not null check (length(artist_id) between 1 and 200),
  -- name, thumbnail_url, channel_id
  artist jsonb not null default '{}'::jsonb check (pg_column_size(artist) <= 8192),
  saved_at timestamptz,
  updated_at timestamptz not null,
  server_updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (user_id, artist_id)
);

-- append only: one row per play, its id is "<device id>:<local event id>" so a retry never doubles a play
create table if not exists public.etc_listening_history (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  event_id text not null check (length(event_id) between 3 and 120),
  song_id text not null check (length(song_id) between 1 and 200),
  song jsonb not null default '{}'::jsonb check (pg_column_size(song) <= 16384),
  played_at timestamptz not null,
  play_ms bigint not null default 0 check (play_ms >= 0),
  device_id text,
  server_updated_at timestamptz not null default now(),
  primary key (user_id, event_id)
);

create table if not exists public.etc_preferences (
  user_id uuid primary key default auth.uid() references auth.users (id) on delete cascade,
  prefs jsonb not null default '{}'::jsonb check (pg_column_size(prefs) <= 262144),
  updated_at timestamptz not null,
  server_updated_at timestamptz not null default now(),
  updated_by_device text
);

-- recently played is the newest play of each song, read straight from the history (RLS applies through it)
create or replace view public.etc_recently_played
with (security_invoker = true) as
select distinct on (user_id, song_id) user_id, song_id, song, played_at, device_id
from public.etc_listening_history
order by user_id, song_id, played_at desc;

-- indexes the incremental pull walks
create index if not exists etc_playlists_pull on public.etc_playlists (user_id, server_updated_at);
create index if not exists etc_favorites_pull on public.etc_favorites (user_id, server_updated_at);
create index if not exists etc_saved_albums_pull on public.etc_saved_albums (user_id, server_updated_at);
create index if not exists etc_saved_artists_pull on public.etc_saved_artists (user_id, server_updated_at);
create index if not exists etc_history_pull on public.etc_listening_history (user_id, server_updated_at);
create index if not exists etc_history_played on public.etc_listening_history (user_id, played_at desc);

-- server time on every write, and the newer edit wins on updates
do $$
declare t text;
begin
  foreach t in array array['etc_playlists', 'etc_favorites', 'etc_saved_albums', 'etc_saved_artists', 'etc_preferences'] loop
    execute format('drop trigger if exists etc_touch_insert on public.%I', t);
    execute format('create trigger etc_touch_insert before insert on public.%I for each row execute function public.etc_touch_server_time()', t);
    execute format('drop trigger if exists etc_keep_newer on public.%I', t);
    execute format('create trigger etc_keep_newer before update on public.%I for each row execute function public.etc_keep_newer()', t);
  end loop;
end;
$$;

drop trigger if exists etc_touch_insert on public.etc_listening_history;
create trigger etc_touch_insert before insert on public.etc_listening_history
  for each row execute function public.etc_touch_server_time();

-- ---------------------------------------------------------------------------------------------------------
-- row level security: each signed-in user sees and changes only their own rows

do $$
declare t text;
begin
  foreach t in array array['etc_profiles', 'etc_devices', 'etc_playlists', 'etc_playlist_tracks', 'etc_favorites',
                           'etc_saved_albums', 'etc_saved_artists', 'etc_listening_history', 'etc_preferences'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('alter table public.%I force row level security', t);
    execute format('drop policy if exists etc_own_rows on public.%I', t);
    execute format('create policy etc_own_rows on public.%I for all to authenticated
                    using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id)', t);
    execute format('revoke all on public.%I from anon', t);
    execute format('grant select, insert, update, delete on public.%I to authenticated', t);
  end loop;
end;
$$;

-- profiles are created by the trigger above; the app may read and update its own, not invent other ones
revoke insert on public.etc_profiles from authenticated;
-- history is append only from the app (deleting all of it goes through etc_delete_my_cloud_data)
revoke update on public.etc_listening_history from authenticated;

revoke all on public.etc_recently_played from anon;
grant select on public.etc_recently_played to authenticated;

-- ---------------------------------------------------------------------------------------------------------
-- rpc

-- one playlist and its whole track list in one step, so other devices never see half an edit;
-- returns applied = false when the cloud already holds a newer edit, and the app pulls that instead
create or replace function public.etc_put_playlist(p jsonb, tracks jsonb)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  incoming timestamptz := (p ->> 'updated_at')::timestamptz;
  existing timestamptz;
  stamped timestamptz;
begin
  if uid is null then
    raise exception 'not signed in' using errcode = '28000';
  end if;
  if jsonb_typeof(tracks) <> 'array' or jsonb_array_length(tracks) > 10000 then
    raise exception 'tracks must be an array of at most 10000 songs' using errcode = '22023';
  end if;

  select updated_at into existing from public.etc_playlists
  where user_id = uid and playlist_id = p ->> 'playlist_id' for update;
  if existing is not null and existing > incoming then
    return jsonb_build_object('applied', false, 'updated_at', existing);
  end if;

  insert into public.etc_playlists as pl (user_id, playlist_id, name, description, thumbnail_url, browse_id, is_editable,
                                          bookmarked_at, created_at, track_count, updated_at, deleted_at, origin_device)
  values (uid, p ->> 'playlist_id', p ->> 'name', p ->> 'description', p ->> 'thumbnail_url', p ->> 'browse_id',
          coalesce((p ->> 'is_editable')::boolean, true), (p ->> 'bookmarked_at')::timestamptz, (p ->> 'created_at')::timestamptz,
          jsonb_array_length(tracks), incoming, (p ->> 'deleted_at')::timestamptz, p ->> 'origin_device')
  on conflict (user_id, playlist_id) do update set
    name = excluded.name, description = excluded.description, thumbnail_url = excluded.thumbnail_url,
    browse_id = excluded.browse_id, is_editable = excluded.is_editable, bookmarked_at = excluded.bookmarked_at,
    created_at = coalesce(pl.created_at, excluded.created_at), track_count = excluded.track_count,
    updated_at = excluded.updated_at, deleted_at = excluded.deleted_at, origin_device = excluded.origin_device
  returning server_updated_at into stamped;

  delete from public.etc_playlist_tracks where user_id = uid and playlist_id = p ->> 'playlist_id';
  insert into public.etc_playlist_tracks (user_id, playlist_id, position, song_id, set_video_id, song)
  select uid, p ->> 'playlist_id', (t.ordinality - 1)::int, t.value ->> 'song_id', t.value ->> 'set_video_id',
         coalesce(t.value -> 'song', '{}'::jsonb)
  from jsonb_array_elements(tracks) with ordinality as t(value, ordinality);

  return jsonb_build_object('applied', true, 'server_updated_at', stamped);
end;
$$;

-- what's in the cloud, for the first sign-in on a device ("we found a library with ...")
create or replace function public.etc_cloud_summary()
returns jsonb
language sql
security invoker
stable
set search_path = ''
as $$
  select jsonb_build_object(
    'playlists', (select count(*) from public.etc_playlists where user_id = auth.uid() and deleted_at is null),
    'favorites', (select count(*) from public.etc_favorites where user_id = auth.uid() and deleted_at is null),
    'albums', (select count(*) from public.etc_saved_albums where user_id = auth.uid() and deleted_at is null),
    'artists', (select count(*) from public.etc_saved_artists where user_id = auth.uid() and deleted_at is null),
    'plays', (select count(*) from public.etc_listening_history where user_id = auth.uid()),
    'devices', (select count(*) from public.etc_devices where user_id = auth.uid()),
    'has_preferences', exists (select 1 from public.etc_preferences where user_id = auth.uid())
  );
$$;

-- deletes everything this user keeps in ETC Cloud but keeps the account itself; sync turns off
create or replace function public.etc_delete_my_cloud_data()
returns void
language plpgsql
security invoker
set search_path = ''
as $$
declare uid uuid := auth.uid();
begin
  if uid is null then
    raise exception 'not signed in' using errcode = '28000';
  end if;
  delete from public.etc_playlists where user_id = uid;
  delete from public.etc_favorites where user_id = uid;
  delete from public.etc_saved_albums where user_id = uid;
  delete from public.etc_saved_artists where user_id = uid;
  delete from public.etc_listening_history where user_id = uid;
  delete from public.etc_preferences where user_id = uid;
  delete from public.etc_devices where user_id = uid;
  update public.etc_profiles set cloud_sync_enabled = false, updated_at = now() where user_id = uid;
end;
$$;

-- history has no update grant, so clearing it needs the function above; allow deleting own history rows too
grant execute on function public.etc_put_playlist(jsonb, jsonb) to authenticated;
grant execute on function public.etc_cloud_summary() to authenticated;
grant execute on function public.etc_delete_my_cloud_data() to authenticated;
revoke execute on function public.etc_put_playlist(jsonb, jsonb) from anon;
revoke execute on function public.etc_cloud_summary() from anon;
revoke execute on function public.etc_delete_my_cloud_data() from anon;

-- tombstones older than 30 days are purged; schedule with pg_cron if it's enabled:
--   select cron.schedule('etc-purge-tombstones', '17 3 * * *', $$select public.etc_purge_tombstones()$$);
create or replace function public.etc_purge_tombstones()
returns void
language sql
security definer
set search_path = ''
as $$
  delete from public.etc_playlists where deleted_at < now() - interval '30 days';
  delete from public.etc_favorites where deleted_at < now() - interval '30 days';
  delete from public.etc_saved_albums where deleted_at < now() - interval '30 days';
  delete from public.etc_saved_artists where deleted_at < now() - interval '30 days';
$$;
revoke execute on function public.etc_purge_tombstones() from public, anon, authenticated;

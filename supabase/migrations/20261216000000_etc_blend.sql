-- REPLAY Blend (ETC Labs addition)
--
-- A Blend mixes the music taste of two or more REPLAY users into one shared playlist. Android and Windows use exactly
-- this backend, so a Blend made on one shows up on the other for the same account.
--
-- Privacy:
--   * Each member uploads only a short taste summary (their top songs and artists, with weights, and the songs they've
--     turned down) to etc_blend_taste. Nobody can read another member's summary, not even other members of the same
--     Blend: the playlist and the compatibility are worked out here, server-side, by etc_blend_generate.
--   * What members see of each other is what a Blend needs: usernames and pictures, the shared playlist (with a reason
--     per song), the artists they have in common, and the activity log.
--   * Joining is always explicit: an invite code or a username invitation the invitee accepts. Leaving deletes the
--     member's taste summary at once.
-- Security: RLS on every table; every change goes through a SECURITY DEFINER function that checks membership itself.

create extension if not exists pgcrypto with schema extensions;

-- ---------------------------------------------------------------------------------------------------------
-- tables

create table if not exists public.etc_blends (
  id uuid primary key default gen_random_uuid(),
  name text not null check (length(trim(name)) between 1 and 60),
  created_by uuid references auth.users (id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  generated_at timestamptz,
  -- what the playlist was last built from, so a refresh with nothing new does nothing
  generated_from text,
  compatibility jsonb not null default '{}'::jsonb
);

create table if not exists public.etc_blend_members (
  blend_id uuid not null references public.etc_blends (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  role text not null default 'member' check (role in ('owner', 'member')),
  username text,
  avatar_url text,
  joined_at timestamptz not null default now(),
  primary key (blend_id, user_id)
);
create index if not exists etc_blend_members_user on public.etc_blend_members (user_id);

create table if not exists public.etc_blend_taste (
  blend_id uuid not null,
  user_id uuid not null default auth.uid(),
  taste jsonb not null check (pg_column_size(taste) <= 196608),
  updated_at timestamptz not null default now(),
  primary key (blend_id, user_id),
  foreign key (blend_id, user_id) references public.etc_blend_members (blend_id, user_id) on delete cascade
);

create table if not exists public.etc_blend_tracks (
  blend_id uuid not null references public.etc_blends (id) on delete cascade,
  position integer not null check (position >= 0),
  song_id text not null,
  song jsonb not null default '{}'::jsonb,
  -- shared | shared_artist | discovery | pick
  reason text not null,
  -- usernames the song comes from (never more than the Blend's own members)
  via text[] not null default '{}',
  primary key (blend_id, position)
);

create table if not exists public.etc_blend_codes (
  code text primary key,
  blend_id uuid not null references public.etc_blends (id) on delete cascade,
  created_by uuid references auth.users (id) on delete set null,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default now() + interval '7 days',
  max_uses integer not null default 10 check (max_uses between 1 and 50),
  uses integer not null default 0,
  revoked boolean not null default false
);

create table if not exists public.etc_blend_invitations (
  id uuid primary key default gen_random_uuid(),
  blend_id uuid not null references public.etc_blends (id) on delete cascade,
  invitee uuid not null references auth.users (id) on delete cascade,
  invited_by uuid references auth.users (id) on delete set null,
  -- shown to the invitee, who can't read the Blend itself until they join
  blend_name text not null,
  inviter_username text,
  status text not null default 'pending' check (status in ('pending', 'accepted', 'declined')),
  created_at timestamptz not null default now(),
  responded_at timestamptz,
  unique (blend_id, invitee)
);
create index if not exists etc_blend_invitations_invitee on public.etc_blend_invitations (invitee, status);

create table if not exists public.etc_blend_activity (
  id bigserial primary key,
  blend_id uuid not null references public.etc_blends (id) on delete cascade,
  at timestamptz not null default now(),
  kind text not null check (kind in ('created', 'joined', 'left', 'removed', 'refreshed', 'renamed', 'invited')),
  actor text,
  detail text
);
create index if not exists etc_blend_activity_blend on public.etc_blend_activity (blend_id, at desc);

-- ---------------------------------------------------------------------------------------------------------
-- membership check (definer, so policies don't recurse through etc_blend_members' own RLS)

create or replace function public.etc_is_blend_member(p_blend uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (select 1 from public.etc_blend_members m where m.blend_id = p_blend and m.user_id = auth.uid());
$$;

-- ---------------------------------------------------------------------------------------------------------
-- row level security

alter table public.etc_blends enable row level security;
alter table public.etc_blend_members enable row level security;
alter table public.etc_blend_taste enable row level security;
alter table public.etc_blend_tracks enable row level security;
alter table public.etc_blend_codes enable row level security;
alter table public.etc_blend_invitations enable row level security;
alter table public.etc_blend_activity enable row level security;
alter table public.etc_blends force row level security;
alter table public.etc_blend_members force row level security;
alter table public.etc_blend_taste force row level security;
alter table public.etc_blend_tracks force row level security;
alter table public.etc_blend_codes force row level security;
alter table public.etc_blend_invitations force row level security;
alter table public.etc_blend_activity force row level security;

revoke all on public.etc_blends, public.etc_blend_members, public.etc_blend_taste, public.etc_blend_tracks,
  public.etc_blend_codes, public.etc_blend_invitations, public.etc_blend_activity from anon, authenticated;

-- members read their Blends, co-members, the playlist, codes and activity; nothing is written directly except
-- one's own taste summary
grant select on public.etc_blends, public.etc_blend_members, public.etc_blend_tracks, public.etc_blend_codes,
  public.etc_blend_activity, public.etc_blend_invitations to authenticated;
grant select, insert, update, delete on public.etc_blend_taste to authenticated;

drop policy if exists etc_blends_members on public.etc_blends;
create policy etc_blends_members on public.etc_blends for select to authenticated
  using (public.etc_is_blend_member(id));
drop policy if exists etc_blend_members_members on public.etc_blend_members;
create policy etc_blend_members_members on public.etc_blend_members for select to authenticated
  using (public.etc_is_blend_member(blend_id));
drop policy if exists etc_blend_tracks_members on public.etc_blend_tracks;
create policy etc_blend_tracks_members on public.etc_blend_tracks for select to authenticated
  using (public.etc_is_blend_member(blend_id));
drop policy if exists etc_blend_codes_members on public.etc_blend_codes;
create policy etc_blend_codes_members on public.etc_blend_codes for select to authenticated
  using (public.etc_is_blend_member(blend_id));
drop policy if exists etc_blend_activity_members on public.etc_blend_activity;
create policy etc_blend_activity_members on public.etc_blend_activity for select to authenticated
  using (public.etc_is_blend_member(blend_id));
drop policy if exists etc_blend_invitations_own on public.etc_blend_invitations;
create policy etc_blend_invitations_own on public.etc_blend_invitations for select to authenticated
  using (invitee = (select auth.uid()) or public.etc_is_blend_member(blend_id));
-- one's own taste summary only, and only in a Blend one belongs to
drop policy if exists etc_blend_taste_own on public.etc_blend_taste;
create policy etc_blend_taste_own on public.etc_blend_taste for all to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()) and public.etc_is_blend_member(blend_id));

-- ---------------------------------------------------------------------------------------------------------
-- helpers

create or replace function public.etc_blend_log(p_blend uuid, p_kind text, p_actor text, p_detail text default null)
returns void
language sql
security definer
set search_path = ''
as $$
  insert into public.etc_blend_activity (blend_id, kind, actor, detail) values (p_blend, p_kind, p_actor, p_detail);
$$;

create or replace function public.etc_my_blend_name()
returns text
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce(p.username, 'REPLAY listener') from public.etc_profiles p where p.user_id = auth.uid();
$$;

-- ---------------------------------------------------------------------------------------------------------
-- create, invite, join, respond, leave, remove, rename

create or replace function public.etc_blend_create(p_name text)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  bid uuid;
  me text;
  pic text;
begin
  if uid is null then raise exception 'not signed in' using errcode = '28000'; end if;
  if (select count(*) from public.etc_blend_members where user_id = uid) >= 20 then
    raise exception 'blend_limit' using errcode = '54000';
  end if;
  select coalesce(username, 'REPLAY listener'), avatar_url into me, pic from public.etc_profiles where user_id = uid;
  insert into public.etc_blends (name, created_by) values (left(trim(coalesce(nullif(trim(p_name), ''), 'Blend')), 60), uid)
    returning id into bid;
  insert into public.etc_blend_members (blend_id, user_id, role, username, avatar_url) values (bid, uid, 'owner', me, pic);
  perform public.etc_blend_log(bid, 'created', me);
  return bid;
end;
$$;

create or replace function public.etc_blend_new_code(p_blend uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  c text;
begin
  if not public.etc_is_blend_member(p_blend) then raise exception 'not_member' using errcode = '42501'; end if;
  -- 10 characters from an alphabet without look-alikes: about 50 bits, unguessable within the code's 7 days
  select string_agg(substr('ABCDEFGHJKLMNPQRSTUVWXYZ23456789', (get_byte(b, i) % 32) + 1, 1), '')
    into c from (select extensions.gen_random_bytes(10) as b) r, generate_series(0, 9) as i;
  insert into public.etc_blend_codes (code, blend_id, created_by) values (c, p_blend, auth.uid());
  return c;
end;
$$;

create or replace function public.etc_blend_preview(p_code text)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  rec record;
begin
  if auth.uid() is null then raise exception 'not signed in' using errcode = '28000'; end if;
  select c.blend_id, b.name, b.created_at, c.expires_at, c.uses, c.max_uses, c.revoked into rec
  from public.etc_blend_codes c join public.etc_blends b on b.id = c.blend_id
  where c.code = upper(trim(p_code));
  if not found or rec.revoked or rec.expires_at < now() or rec.uses >= rec.max_uses then
    return jsonb_build_object('valid', false);
  end if;
  return jsonb_build_object(
    'valid', true,
    'blend_id', rec.blend_id,
    'name', rec.name,
    'created_at', rec.created_at,
    'already_member', public.etc_is_blend_member(rec.blend_id),
    'members', (select jsonb_agg(jsonb_build_object('username', m.username, 'avatar_url', m.avatar_url) order by m.joined_at)
                from public.etc_blend_members m where m.blend_id = rec.blend_id)
  );
end;
$$;

create or replace function public.etc_blend_add_member(p_blend uuid, p_user uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  me text;
  pic text;
begin
  if (select count(*) from public.etc_blend_members where blend_id = p_blend) >= 10 then
    raise exception 'blend_full' using errcode = '54000';
  end if;
  select coalesce(username, 'REPLAY listener'), avatar_url into me, pic from public.etc_profiles where user_id = p_user;
  insert into public.etc_blend_members (blend_id, user_id, role, username, avatar_url) values (p_blend, p_user, 'member', me, pic)
    on conflict do nothing;
  if found then
    update public.etc_blends set updated_at = now() where id = p_blend;
    perform public.etc_blend_log(p_blend, 'joined', me);
  end if;
end;
$$;

create or replace function public.etc_blend_join(p_code text)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  rec record;
begin
  if uid is null then raise exception 'not signed in' using errcode = '28000'; end if;
  select * into rec from public.etc_blend_codes where code = upper(trim(p_code)) for update;
  if not found or rec.revoked or rec.expires_at < now() or rec.uses >= rec.max_uses then
    raise exception 'invalid_code' using errcode = '22023';
  end if;
  if not public.etc_is_blend_member(rec.blend_id) then
    perform public.etc_blend_add_member(rec.blend_id, uid);
    update public.etc_blend_codes set uses = uses + 1 where code = rec.code;
  end if;
  return rec.blend_id;
end;
$$;

create or replace function public.etc_blend_invite(p_blend uuid, p_username text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  target uuid;
  me text := public.etc_my_blend_name();
  bname text;
begin
  if not public.etc_is_blend_member(p_blend) then raise exception 'not_member' using errcode = '42501'; end if;
  select user_id into target from public.etc_profiles where username_key = lower(trim(p_username));
  if target is null or target = auth.uid() then return false; end if;
  if exists (select 1 from public.etc_blend_members where blend_id = p_blend and user_id = target) then return true; end if;
  if (select count(*) from public.etc_blend_invitations where invited_by = auth.uid() and created_at > now() - interval '1 day') >= 30 then
    raise exception 'invite_limit' using errcode = '54000';
  end if;
  select name into bname from public.etc_blends where id = p_blend;
  insert into public.etc_blend_invitations (blend_id, invitee, invited_by, blend_name, inviter_username)
    values (p_blend, target, auth.uid(), bname, me)
    on conflict (blend_id, invitee) do update set status = 'pending', invited_by = excluded.invited_by,
      inviter_username = excluded.inviter_username, blend_name = excluded.blend_name, created_at = now(), responded_at = null;
  perform public.etc_blend_log(p_blend, 'invited', me);
  return true;
end;
$$;

create or replace function public.etc_blend_respond(p_invitation uuid, p_accept boolean)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  rec record;
begin
  select * into rec from public.etc_blend_invitations where id = p_invitation and invitee = auth.uid() for update;
  if not found or rec.status <> 'pending' then raise exception 'no_invitation' using errcode = '22023'; end if;
  update public.etc_blend_invitations set status = case when p_accept then 'accepted' else 'declined' end, responded_at = now()
    where id = p_invitation;
  if p_accept then
    perform public.etc_blend_add_member(rec.blend_id, auth.uid());
    return rec.blend_id;
  end if;
  return null;
end;
$$;

create or replace function public.etc_blend_leave(p_blend uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  was_owner boolean;
  me text;
begin
  select role = 'owner', username into was_owner, me from public.etc_blend_members where blend_id = p_blend and user_id = uid;
  if was_owner is null then raise exception 'not_member' using errcode = '42501'; end if;
  delete from public.etc_blend_members where blend_id = p_blend and user_id = uid;
  if not exists (select 1 from public.etc_blend_members where blend_id = p_blend) then
    delete from public.etc_blends where id = p_blend;
    return;
  end if;
  if was_owner then
    update public.etc_blend_members set role = 'owner'
    where (blend_id, user_id) = (select blend_id, user_id from public.etc_blend_members where blend_id = p_blend order by joined_at limit 1);
  end if;
  update public.etc_blends set updated_at = now() where id = p_blend;
  perform public.etc_blend_log(p_blend, 'left', me);
end;
$$;

create or replace function public.etc_blend_remove(p_blend uuid, p_user uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  who text;
begin
  if not exists (select 1 from public.etc_blend_members where blend_id = p_blend and user_id = auth.uid() and role = 'owner') then
    raise exception 'not_owner' using errcode = '42501';
  end if;
  if p_user = auth.uid() then raise exception 'use_leave' using errcode = '22023'; end if;
  delete from public.etc_blend_members where blend_id = p_blend and user_id = p_user returning username into who;
  if who is not null then
    update public.etc_blends set updated_at = now() where id = p_blend;
    perform public.etc_blend_log(p_blend, 'removed', public.etc_my_blend_name(), who);
  end if;
end;
$$;

create or replace function public.etc_blend_rename(p_blend uuid, p_name text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not exists (select 1 from public.etc_blend_members where blend_id = p_blend and user_id = auth.uid() and role = 'owner') then
    raise exception 'not_owner' using errcode = '42501';
  end if;
  if length(trim(coalesce(p_name, ''))) not between 1 and 60 then raise exception 'bad_name' using errcode = '22023'; end if;
  update public.etc_blends set name = trim(p_name), updated_at = now() where id = p_blend;
  update public.etc_blend_invitations set blend_name = trim(p_name) where blend_id = p_blend and status = 'pending';
  perform public.etc_blend_log(p_blend, 'renamed', public.etc_my_blend_name(), trim(p_name));
end;
$$;

-- ---------------------------------------------------------------------------------------------------------
-- the shared playlist and compatibility
--
-- taste summary, as each app uploads it (built from that member's own listening; see docs/etc/BLEND.md):
--   { "songs":   [ { "id": "...", "w": 0..1, "song": { id, title, artists: [{id, name}], thumbnail_url, duration, ... } } ],  up to 150
--     "artists": [ { "key": "lowercase name", "name": "...", "w": 0..1 } ],                                                  up to 60
--     "skip":    [ "song id", ... ] }                                                                                        up to 300
--
-- songs are scored by compatibility, never by taking turns:
--   shared        a song two or more members both play or like               2 + sum of their weights
--   shared_artist one member's song by an artist another member also plays  1 + song weight + the other member's artist weight
--                 (a discovery for that other member, chosen because their tastes meet at that artist)
--   pick          a member's strong favourite with no overlap, only to fill   0.35 x weight, at most 20% of the playlist
-- any song a member has turned down is left out. Each member's share of non-shared songs is capped, so one heavy
-- listener can't take the whole Blend over.

create or replace function public.etc_blend_generate(p_blend uuid, p_force boolean default false)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  b record;
  fingerprint text;
  member_count integer;
  tasted integer;
  artist_sim numeric := 0;
  song_sim numeric := 0;
  pairs integer := 0;
  score integer;
  common jsonb;
  shared_n integer;
  total integer;
begin
  if not public.etc_is_blend_member(p_blend) then raise exception 'not_member' using errcode = '42501'; end if;
  select * into b from public.etc_blends where id = p_blend for update;

  select count(*) into member_count from public.etc_blend_members where blend_id = p_blend;
  select count(*) into tasted from public.etc_blend_taste where blend_id = p_blend;
  -- what the playlist depends on: who's in, and when each summary last changed
  select string_agg(m.user_id::text || ':' || coalesce(extract(epoch from t.updated_at)::bigint::text, '-'), ',' order by m.user_id)
    into fingerprint
  from public.etc_blend_members m left join public.etc_blend_taste t on t.blend_id = m.blend_id and t.user_id = m.user_id
  where m.blend_id = p_blend;

  if tasted < 2 then
    return jsonb_build_object('status', 'waiting', 'members', member_count, 'ready', tasted);
  end if;
  if b.generated_from = fingerprint and not p_force then
    return jsonb_build_object('status', 'unchanged', 'generated_at', b.generated_at);
  end if;
  if p_force and b.generated_at > now() - interval '60 seconds' and b.generated_from = fingerprint then
    return jsonb_build_object('status', 'unchanged', 'generated_at', b.generated_at);
  end if;

  create temporary table if not exists blend_songs (user_id uuid, song_id text, w numeric, song jsonb, artist_key text) on commit drop;
  create temporary table if not exists blend_artists (user_id uuid, artist_key text, name text, w numeric) on commit drop;
  create temporary table if not exists blend_skip (song_id text) on commit drop;
  create temporary table if not exists blend_pick (song_id text, song jsonb, reason text, via text[], score numeric, owner uuid) on commit drop;
  truncate pg_temp.blend_songs, pg_temp.blend_artists, pg_temp.blend_skip, pg_temp.blend_pick;

  insert into pg_temp.blend_songs
  select t.user_id, s ->> 'id', least(greatest(coalesce((s ->> 'w')::numeric, 0), 0), 1), coalesce(s -> 'song', '{}'::jsonb),
         lower(coalesce(s -> 'song' -> 'artists' -> 0 ->> 'name', ''))
  from public.etc_blend_taste t, jsonb_array_elements(coalesce(t.taste -> 'songs', '[]'::jsonb)) with ordinality as x(s, n)
  where t.blend_id = p_blend and x.n <= 150 and coalesce(s ->> 'id', '') <> '';
  insert into pg_temp.blend_artists
  select t.user_id, lower(a ->> 'key'), a ->> 'name', least(greatest(coalesce((a ->> 'w')::numeric, 0), 0), 1)
  from public.etc_blend_taste t, jsonb_array_elements(coalesce(t.taste -> 'artists', '[]'::jsonb)) with ordinality as x(a, n)
  where t.blend_id = p_blend and x.n <= 60 and coalesce(a ->> 'key', '') <> '';
  insert into pg_temp.blend_skip
  select distinct jsonb_array_elements_text(coalesce(t.taste -> 'skip', '[]'::jsonb))
  from public.etc_blend_taste t where t.blend_id = p_blend;

  -- shared songs
  insert into pg_temp.blend_pick (song_id, song, reason, via, score, owner)
  select s.song_id, (array_agg(s.song))[1], 'shared',
         array_agg(distinct m.username), 2 + sum(s.w), null
  from pg_temp.blend_songs s join public.etc_blend_members m on m.blend_id = p_blend and m.user_id = s.user_id
  where s.song_id not in (select song_id from pg_temp.blend_skip)
  group by s.song_id
  having count(distinct s.user_id) >= 2;

  -- one member's song by an artist another member plays: compatible discoveries
  insert into pg_temp.blend_pick (song_id, song, reason, via, score, owner)
  select distinct on (s.song_id) s.song_id, s.song, 'shared_artist', array[m.username], 1 + s.w + a.w, s.user_id
  from pg_temp.blend_songs s
  join pg_temp.blend_artists a on a.artist_key = s.artist_key and a.user_id <> s.user_id
  join public.etc_blend_members m on m.blend_id = p_blend and m.user_id = s.user_id
  where s.artist_key <> ''
    and s.song_id not in (select song_id from pg_temp.blend_skip)
    and s.song_id not in (select song_id from pg_temp.blend_pick)
    and not exists (select 1 from pg_temp.blend_songs o where o.song_id = s.song_id and o.user_id = a.user_id)
  order by s.song_id, 1 + s.w + a.w desc;

  -- strong favourites without overlap, only to fill
  insert into pg_temp.blend_pick (song_id, song, reason, via, score, owner)
  select distinct on (s.song_id) s.song_id, s.song, 'pick', array[m.username], 0.35 * s.w, s.user_id
  from pg_temp.blend_songs s join public.etc_blend_members m on m.blend_id = p_blend and m.user_id = s.user_id
  where s.w >= 0.5
    and s.song_id not in (select song_id from pg_temp.blend_skip)
    and s.song_id not in (select song_id from pg_temp.blend_pick)
  order by s.song_id, s.w desc;

  delete from public.etc_blend_tracks where blend_id = p_blend;
  with ranked as (
    select p.*,
           row_number() over (partition by p.owner, p.reason order by p.score desc) as per_owner,
           row_number() over (partition by p.reason order by p.score desc) as per_reason
    from pg_temp.blend_pick p
  ), chosen as (
    select * from ranked
    where reason = 'shared'
       or (reason = 'shared_artist' and per_owner <= greatest(6, 30 / greatest(member_count, 1)))
       or (reason = 'pick' and per_owner <= 4 and per_reason <= 10)
    order by case reason when 'shared' then 0 when 'shared_artist' then 1 else 2 end, score desc
    limit 50
  ), turns as (
    select *, row_number() over (partition by coalesce(owner::text, reason) order by score desc) as turn from chosen
  ), ordered as (
    -- spread reasons and owners through the list instead of blocks of one kind
    select *, (row_number() over (order by turn, score desc) - 1)::integer as pos from turns
  )
  insert into public.etc_blend_tracks (blend_id, position, song_id, song, reason, via)
  select p_blend, pos, song_id, song, reason, via from ordered;

  -- compatibility: weighted overlap of top artists and top songs, averaged over each pair of members
  select coalesce(avg(sim), 0), count(*) into artist_sim, pairs from (
    select sum(least(j.w1, j.w2)) / nullif(sum(greatest(j.w1, j.w2)), 0) as sim
    from (select distinct user_id from pg_temp.blend_artists) u1
    join (select distinct user_id from pg_temp.blend_artists) u2 on u1.user_id < u2.user_id
    cross join lateral (
      select coalesce(a1.w, 0) as w1, coalesce(a2.w, 0) as w2
      from (select artist_key, w from pg_temp.blend_artists where user_id = u1.user_id) a1
      full join (select artist_key, w from pg_temp.blend_artists where user_id = u2.user_id) a2 using (artist_key)
    ) j
    group by u1.user_id, u2.user_id
  ) s;
  select coalesce(avg(sim), 0) into song_sim from (
    select sum(least(j.w1, j.w2)) / nullif(sum(greatest(j.w1, j.w2)), 0) as sim
    from (select distinct user_id from pg_temp.blend_songs) u1
    join (select distinct user_id from pg_temp.blend_songs) u2 on u1.user_id < u2.user_id
    cross join lateral (
      select coalesce(s1.w, 0) as w1, coalesce(s2.w, 0) as w2
      from (select song_id, w from pg_temp.blend_songs where user_id = u1.user_id) s1
      full join (select song_id, w from pg_temp.blend_songs where user_id = u2.user_id) s2 using (song_id)
    ) j
    group by u1.user_id, u2.user_id
  ) s;
  -- overlap of two people's top lists is naturally small, so it's scaled to read as a familiar 0-100: the square root
  -- lifts small overlaps without inventing any (0 stays 0, identical tastes give 100)
  score := round(100 * sqrt(least(1, 0.7 * artist_sim + 0.3 * song_sim)))::integer;
  select coalesce(jsonb_agg(name order by w desc), '[]'::jsonb) into common from (
    select min(name) as name, sum(w) as w from pg_temp.blend_artists group by artist_key having count(distinct user_id) >= 2
    order by sum(w) desc limit 8
  ) c;
  select count(*) into shared_n from public.etc_blend_tracks where blend_id = p_blend and reason = 'shared';
  select count(*) into total from public.etc_blend_tracks where blend_id = p_blend;

  update public.etc_blends set
    generated_at = now(),
    generated_from = fingerprint,
    updated_at = now(),
    compatibility = jsonb_build_object(
      'score', score,
      'artist_overlap', round(artist_sim * 100),
      'song_overlap', round(song_sim * 100),
      'common_artists', common,
      'shared_songs', shared_n,
      'tracks', total,
      'members_with_taste', tasted,
      'basis', 'How much your top artists (70%) and top songs (30%) overlap, from what each of you plays and likes in REPLAY. A rough guide, not a measurement.'
    )
  where id = p_blend;
  perform public.etc_blend_log(p_blend, 'refreshed', public.etc_my_blend_name(), total::text);
  return jsonb_build_object('status', 'generated', 'tracks', total, 'score', score);
end;
$$;

-- ---------------------------------------------------------------------------------------------------------
-- grants: app roles get only the functions they call; service_role gets the tables (newer projects grant nothing)

revoke all on function public.etc_is_blend_member(uuid), public.etc_blend_log(uuid, text, text, text),
  public.etc_my_blend_name(), public.etc_blend_create(text), public.etc_blend_new_code(uuid), public.etc_blend_preview(text),
  public.etc_blend_add_member(uuid, uuid), public.etc_blend_join(text), public.etc_blend_invite(uuid, text),
  public.etc_blend_respond(uuid, boolean), public.etc_blend_leave(uuid), public.etc_blend_remove(uuid, uuid),
  public.etc_blend_rename(uuid, text), public.etc_blend_generate(uuid, boolean)
  from public, anon, authenticated;
grant execute on function public.etc_is_blend_member(uuid), public.etc_blend_create(text), public.etc_blend_new_code(uuid),
  public.etc_blend_preview(text), public.etc_blend_join(text), public.etc_blend_invite(uuid, text),
  public.etc_blend_respond(uuid, boolean), public.etc_blend_leave(uuid), public.etc_blend_remove(uuid, uuid),
  public.etc_blend_rename(uuid, text), public.etc_blend_generate(uuid, boolean)
  to authenticated;
grant select, insert, update, delete on public.etc_blends, public.etc_blend_members, public.etc_blend_taste,
  public.etc_blend_tracks, public.etc_blend_codes, public.etc_blend_invitations, public.etc_blend_activity to service_role;
grant usage, select on sequence public.etc_blend_activity_id_seq to service_role;

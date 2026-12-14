-- REPLAY Listen Together ("Listen with me") — ETC Labs addition
--
-- One person (the host) listens; others join with an invitation and their own REPLAY plays the same song at the same
-- place, each from its own music source (no audio is ever sent between people). This is not Blend: Blend makes a shared
-- playlist from tastes; this is a live session following one person's playback.
--
-- Security:
--   * every table has row level security; nobody can read a session unless they are its host or a joined guest, and
--     nothing is written directly: only through the security definer functions below, which check who is asking;
--   * invitation codes are 10 random characters (A-Z, 2-9: about 50 bits), stored only as a SHA-256 hash, valid for
--     60 minutes, revoked when the host closes invitations, makes a new one or ends the session;
--   * starting sessions, making invitations, previewing and joining are rate limited per account;
--   * a preview shows only the host's username and picture, the song now playing and how many are listening: no
--     history, playlists, e-mail or account ids;
--   * positions are kept with the server's own time (state_at) so every device can work out where the song is now.

create table if not exists public.etc_listen_sessions (
  id uuid primary key default gen_random_uuid(),
  host_id uuid not null references auth.users (id) on delete cascade,
  status text not null default 'active' check (status in ('active', 'ended')),
  invitations_open boolean not null default true,
  require_approval boolean not null default false,
  guests_can_control boolean not null default false,
  track jsonb,
  position_ms bigint not null default 0,
  playing boolean not null default false,
  state_at timestamptz not null default now(),
  state_version bigint not null default 0,
  created_at timestamptz not null default now(),
  ended_at timestamptz
);
create index if not exists etc_listen_sessions_host on public.etc_listen_sessions (host_id) where status = 'active';

create table if not exists public.etc_listen_members (
  session_id uuid not null references public.etc_listen_sessions (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  role text not null check (role in ('host', 'guest')),
  status text not null check (status in ('pending', 'joined', 'left', 'rejected', 'removed')),
  username text not null,
  avatar_url text,
  joined_at timestamptz not null default now(),
  last_seen timestamptz not null default now(),
  primary key (session_id, user_id)
);

create table if not exists public.etc_listen_invites (
  code_hash text primary key,
  session_id uuid not null references public.etc_listen_sessions (id) on delete cascade,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  revoked boolean not null default false
);
create index if not exists etc_listen_invites_session on public.etc_listen_invites (session_id);

create table if not exists public.etc_listen_attempts (
  user_id uuid not null references auth.users (id) on delete cascade,
  action text not null,
  at timestamptz not null default now()
);
create index if not exists etc_listen_attempts_recent on public.etc_listen_attempts (user_id, action, at);

alter table public.etc_listen_sessions enable row level security;
alter table public.etc_listen_members enable row level security;
alter table public.etc_listen_invites enable row level security;
alter table public.etc_listen_attempts enable row level security;

-- a host or joined guest of the session (also what lets realtime deliver its changes to them)
create or replace function public.etc_listen_is_member(p_session uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.etc_listen_members m
    where m.session_id = p_session and m.user_id = auth.uid() and m.status = 'joined'
  );
$$;

drop policy if exists etc_listen_sessions_members on public.etc_listen_sessions;
create policy etc_listen_sessions_members on public.etc_listen_sessions for select to authenticated
  using (public.etc_listen_is_member(id));
drop policy if exists etc_listen_members_members on public.etc_listen_members;
create policy etc_listen_members_members on public.etc_listen_members for select to authenticated
  using (public.etc_listen_is_member(session_id));
-- invites and attempts: no client access at all (only the functions read them)

revoke all on public.etc_listen_sessions, public.etc_listen_members, public.etc_listen_invites, public.etc_listen_attempts from anon;
revoke insert, update, delete on public.etc_listen_sessions, public.etc_listen_members from authenticated;
revoke all on public.etc_listen_invites, public.etc_listen_attempts from authenticated;
grant select on public.etc_listen_sessions, public.etc_listen_members to authenticated;

-- ---------------------------------------------------------------------------------------------------------------
-- helpers

-- counts and records one attempt; raises rate_limited past [p_max] in [p_window]
create or replace function public.etc_listen_limit(p_action text, p_max int, p_window interval)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if (select count(*) from public.etc_listen_attempts a
      where a.user_id = auth.uid() and a.action = p_action and a.at > now() - p_window) >= p_max then
    raise exception 'rate_limited' using errcode = '54000';
  end if;
  insert into public.etc_listen_attempts (user_id, action) values (auth.uid(), p_action);
  delete from public.etc_listen_attempts where at < now() - interval '1 day';
end;
$$;

create or replace function public.etc_listen_hash(p_code text)
returns text
language sql
immutable
set search_path = ''
as $$
  select encode(extensions.digest(upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g')), 'sha256'), 'hex');
$$;

-- a new 10-character invitation for [p_session], the old ones revoked; returns the code and when it expires
create or replace function public.etc_listen_issue_invite(p_session uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  code text;
  expires timestamptz := now() + interval '60 minutes';
begin
  select string_agg(substr(alphabet, (get_byte(r.b, i) % 32) + 1, 1), '')
    into code from (select extensions.gen_random_bytes(10) as b) r, generate_series(0, 9) as i;
  update public.etc_listen_invites set revoked = true where session_id = p_session and not revoked;
  insert into public.etc_listen_invites (code_hash, session_id, expires_at) values (public.etc_listen_hash(code), p_session, expires);
  return jsonb_build_object('code', code, 'expires_at', expires);
end;
$$;

-- the session as members see it, with the server's clock for syncing
create or replace function public.etc_listen_view(p_session uuid)
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select jsonb_build_object(
    'session_id', s.id,
    'status', s.status,
    'is_host', s.host_id = auth.uid(),
    'invitations_open', s.invitations_open,
    'require_approval', s.require_approval,
    'guests_can_control', s.guests_can_control,
    'track', s.track,
    'position_ms', s.position_ms,
    'playing', s.playing,
    'state_at', s.state_at,
    'state_version', s.state_version,
    'server_now', now(),
    'host', (select jsonb_build_object('username', m.username, 'avatar_url', m.avatar_url)
             from public.etc_listen_members m where m.session_id = s.id and m.role = 'host'),
    'members', (select coalesce(jsonb_agg(jsonb_build_object(
                    'user_id', case when s.host_id = auth.uid() then m.user_id end,
                    'username', m.username, 'avatar_url', m.avatar_url, 'role', m.role, 'status', m.status)
                  order by m.joined_at), '[]'::jsonb)
                from public.etc_listen_members m
                where m.session_id = s.id and (m.status = 'joined' or (m.status = 'pending' and s.host_id = auth.uid())))
  )
  from public.etc_listen_sessions s where s.id = p_session;
$$;

-- ---------------------------------------------------------------------------------------------------------------
-- host

-- starts a session (ending any other the host had open) and returns it with its first invitation
create or replace function public.etc_listen_start(p_require_approval boolean default false, p_guests_can_control boolean default false)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  sid uuid;
  me text;
  pic text;
  invite jsonb;
begin
  if uid is null then raise exception 'not signed in' using errcode = '28000'; end if;
  perform public.etc_listen_limit('start', 10, interval '1 hour');
  update public.etc_listen_sessions set status = 'ended', ended_at = now() where host_id = uid and status = 'active';
  update public.etc_listen_invites i set revoked = true
    from public.etc_listen_sessions s where s.id = i.session_id and s.host_id = uid and not i.revoked;
  select coalesce(username, 'REPLAY listener'), avatar_url into me, pic from public.etc_profiles where user_id = uid;
  insert into public.etc_listen_sessions (host_id, require_approval, guests_can_control)
    values (uid, coalesce(p_require_approval, false), coalesce(p_guests_can_control, false)) returning id into sid;
  insert into public.etc_listen_members (session_id, user_id, role, status, username, avatar_url)
    values (sid, uid, 'host', 'joined', coalesce(me, 'REPLAY listener'), pic);
  invite := public.etc_listen_issue_invite(sid);
  return public.etc_listen_view(sid) || jsonb_build_object('invite', invite);
end;
$$;

-- a fresh invitation (the previous one stops working); host only, while invitations are open
create or replace function public.etc_listen_new_invite(p_session uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not exists (select 1 from public.etc_listen_sessions where id = p_session and host_id = auth.uid() and status = 'active' and invitations_open) then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  perform public.etc_listen_limit('invite', 30, interval '1 hour');
  return public.etc_listen_issue_invite(p_session);
end;
$$;

-- host settings; closing invitations revokes every open one
create or replace function public.etc_listen_settings(p_session uuid, p_invitations_open boolean, p_require_approval boolean, p_guests_can_control boolean)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
  update public.etc_listen_sessions
    set invitations_open = coalesce(p_invitations_open, invitations_open),
        require_approval = coalesce(p_require_approval, require_approval),
        guests_can_control = coalesce(p_guests_can_control, guests_can_control)
    where id = p_session and host_id = auth.uid() and status = 'active';
  if not found then raise exception 'not_allowed' using errcode = '42501'; end if;
  if p_invitations_open is false then
    update public.etc_listen_invites set revoked = true where session_id = p_session and not revoked;
  end if;
  return public.etc_listen_view(p_session);
end;
$$;

-- host lets a waiting guest in, or not
create or replace function public.etc_listen_respond(p_session uuid, p_user uuid, p_accept boolean)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not exists (select 1 from public.etc_listen_sessions where id = p_session and host_id = auth.uid() and status = 'active') then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  update public.etc_listen_members set status = case when p_accept then 'joined' else 'rejected' end, last_seen = now()
    where session_id = p_session and user_id = p_user and status = 'pending';
  return public.etc_listen_view(p_session);
end;
$$;

-- host removes a guest
create or replace function public.etc_listen_remove(p_session uuid, p_user uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not exists (select 1 from public.etc_listen_sessions where id = p_session and host_id = auth.uid() and status = 'active') then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  update public.etc_listen_members set status = 'removed' where session_id = p_session and user_id = p_user and role = 'guest';
  return public.etc_listen_view(p_session);
end;
$$;

-- host ends the session: everyone stops following and every invitation stops working
create or replace function public.etc_listen_end(p_session uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  update public.etc_listen_sessions set status = 'ended', ended_at = now(), playing = false, state_at = now(), state_version = state_version + 1
    where id = p_session and host_id = auth.uid() and status = 'active';
  update public.etc_listen_invites set revoked = true where session_id = p_session and not revoked;
end;
$$;

-- ---------------------------------------------------------------------------------------------------------------
-- playback state: the host always; a guest only when the host allows it

create or replace function public.etc_listen_update(p_session uuid, p_track jsonb, p_position_ms bigint, p_playing boolean)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  s record;
  t jsonb;
begin
  select * into s from public.etc_listen_sessions where id = p_session and status = 'active';
  if not found then raise exception 'session_ended' using errcode = 'P0002'; end if;
  if s.host_id <> auth.uid() and not (s.guests_can_control and public.etc_listen_is_member(p_session)) then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  -- only what's needed to find the song again: id, title, artist, album, picture, length
  t := case when p_track is null then null else jsonb_build_object(
    'id', left(p_track ->> 'id', 128),
    'title', left(p_track ->> 'title', 200),
    'artist', left(p_track ->> 'artist', 200),
    'album', left(p_track ->> 'album', 200),
    'artwork', left(p_track ->> 'artwork', 600),
    'duration_ms', (p_track ->> 'duration_ms')::bigint) end;
  update public.etc_listen_sessions
    set track = t, position_ms = greatest(0, coalesce(p_position_ms, 0)), playing = coalesce(p_playing, false),
        state_at = now(), state_version = state_version + 1
    where id = p_session;
  update public.etc_listen_members set last_seen = now() where session_id = p_session and user_id = auth.uid();
  return public.etc_listen_view(p_session);
end;
$$;

-- the session now (members only), also marking this member as still here; used after reconnecting and as a slow check
create or replace function public.etc_listen_state(p_session uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not public.etc_listen_is_member(p_session)
     and not exists (select 1 from public.etc_listen_members where session_id = p_session and user_id = auth.uid() and status = 'pending') then
    return jsonb_build_object('session_id', p_session, 'status', 'gone');
  end if;
  update public.etc_listen_members set last_seen = now() where session_id = p_session and user_id = auth.uid();
  return public.etc_listen_view(p_session)
    || jsonb_build_object('my_status', (select status from public.etc_listen_members where session_id = p_session and user_id = auth.uid()));
end;
$$;

-- ---------------------------------------------------------------------------------------------------------------
-- guests

-- what an invitation leads to, before deciding to join
create or replace function public.etc_listen_preview(p_code text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  inv record;
  s record;
begin
  if auth.uid() is null then raise exception 'not signed in' using errcode = '28000'; end if;
  perform public.etc_listen_limit('preview', 60, interval '1 hour');
  select * into inv from public.etc_listen_invites where code_hash = public.etc_listen_hash(p_code);
  if not found then return jsonb_build_object('valid', false, 'reason', 'invalid'); end if;
  select * into s from public.etc_listen_sessions where id = inv.session_id;
  if s.status <> 'active' then return jsonb_build_object('valid', false, 'reason', 'ended'); end if;
  if inv.revoked or not s.invitations_open then return jsonb_build_object('valid', false, 'reason', 'revoked'); end if;
  if inv.expires_at < now() then return jsonb_build_object('valid', false, 'reason', 'expired'); end if;
  return jsonb_build_object(
    'valid', true,
    'session_id', s.id,
    'is_host', s.host_id = auth.uid(),
    'already_joined', public.etc_listen_is_member(s.id),
    'require_approval', s.require_approval,
    'host', (select jsonb_build_object('username', m.username, 'avatar_url', m.avatar_url)
             from public.etc_listen_members m where m.session_id = s.id and m.role = 'host'),
    'track', case when s.track is null then null else jsonb_build_object(
        'title', s.track ->> 'title', 'artist', s.track ->> 'artist', 'artwork', s.track ->> 'artwork') end,
    'playing', s.playing,
    'listeners', (select count(*) from public.etc_listen_members m where m.session_id = s.id and m.status = 'joined' and m.role = 'guest'),
    'expires_at', inv.expires_at
  );
end;
$$;

-- joins (or asks to join) the session an invitation belongs to; only ever after the person chose Join
create or replace function public.etc_listen_join(p_code text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  inv record;
  s record;
  me text;
  pic text;
  existing text;
  new_status text;
begin
  if uid is null then raise exception 'not signed in' using errcode = '28000'; end if;
  perform public.etc_listen_limit('join', 20, interval '1 hour');
  select * into inv from public.etc_listen_invites where code_hash = public.etc_listen_hash(p_code);
  if not found then raise exception 'invalid_invite' using errcode = 'P0002'; end if;
  select * into s from public.etc_listen_sessions where id = inv.session_id;
  if s.status <> 'active' then raise exception 'session_ended' using errcode = 'P0002'; end if;
  if inv.revoked or not s.invitations_open then raise exception 'invite_revoked' using errcode = 'P0002'; end if;
  if inv.expires_at < now() then raise exception 'invite_expired' using errcode = 'P0002'; end if;
  if s.host_id = uid then raise exception 'own_session' using errcode = '22023'; end if;
  select status into existing from public.etc_listen_members where session_id = s.id and user_id = uid;
  if existing in ('removed', 'rejected') then raise exception 'not_allowed' using errcode = '42501'; end if;
  if (select count(*) from public.etc_listen_members where session_id = s.id and status in ('joined', 'pending')) >= 20 then
    raise exception 'session_full' using errcode = '54000';
  end if;
  select coalesce(username, 'REPLAY listener'), avatar_url into me, pic from public.etc_profiles where user_id = uid;
  new_status := case when existing = 'joined' then 'joined' when s.require_approval then 'pending' else 'joined' end;
  insert into public.etc_listen_members (session_id, user_id, role, status, username, avatar_url)
    values (s.id, uid, 'guest', new_status, coalesce(me, 'REPLAY listener'), pic)
    on conflict (session_id, user_id) do update set status = excluded.status, last_seen = now(), joined_at = now();
  return jsonb_build_object('session_id', s.id, 'status', new_status);
end;
$$;

create or replace function public.etc_listen_leave(p_session uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  update public.etc_listen_members set status = 'left' where session_id = p_session and user_id = auth.uid() and role = 'guest';
end;
$$;

-- ---------------------------------------------------------------------------------------------------------------
-- who may call what: signed-in people only; the helpers are internal

revoke all on function public.etc_listen_limit(text, int, interval) from public, anon, authenticated;
revoke all on function public.etc_listen_issue_invite(uuid) from public, anon, authenticated;
revoke all on function public.etc_listen_view(uuid) from public, anon, authenticated;
revoke all on function public.etc_listen_hash(text) from public, anon;
revoke all on function public.etc_listen_is_member(uuid) from public, anon;
grant execute on function public.etc_listen_is_member(uuid) to authenticated;

do $$
declare f text;
begin
  foreach f in array array[
    'etc_listen_start(boolean, boolean)', 'etc_listen_new_invite(uuid)', 'etc_listen_settings(uuid, boolean, boolean, boolean)',
    'etc_listen_respond(uuid, uuid, boolean)', 'etc_listen_remove(uuid, uuid)', 'etc_listen_end(uuid)',
    'etc_listen_update(uuid, jsonb, bigint, boolean)', 'etc_listen_state(uuid)', 'etc_listen_preview(text)',
    'etc_listen_join(text)', 'etc_listen_leave(uuid)'
  ] loop
    execute format('revoke all on function public.%s from public, anon', f);
    execute format('grant execute on function public.%s to authenticated', f);
  end loop;
end;
$$;

-- realtime: members hear about state changes as they happen (row level security decides who gets them)
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime')
     and not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'etc_listen_sessions') then
    alter publication supabase_realtime add table public.etc_listen_sessions;
  end if;
end;
$$;

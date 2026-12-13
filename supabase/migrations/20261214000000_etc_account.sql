-- ETC Account: username and password sign-in for REPLAY (ETC Labs addition)
--
-- Supabase Auth signs people in by email. REPLAY signs them in by username, so:
--   * each account has a username (3-20 letters, digits, "_" or ".", compared without case) and a REPLAY ID
--     (11 digits), both unique, kept on etc_profiles;
--   * the Edge Functions account-register, account-login and account-recover (supabase/functions/) do the
--     username <-> account mapping on the server with the service-role key, so no client can list emails or
--     look up which account a username belongs to;
--   * an account doesn't need an email: without one it gets a private placeholder address no mail is sent to,
--     and recovery is by the one-time recovery codes shown once at sign-up (stored here only as bcrypt hashes);
--   * login and recovery attempts are rate limited per username and recorded.
-- Passwords are handled by Supabase Auth only (hashed there); no password is ever stored in these tables.

create extension if not exists pgcrypto with schema extensions;

alter table public.etc_profiles add column if not exists username text;
alter table public.etc_profiles add column if not exists username_key text;
alter table public.etc_profiles add column if not exists replay_id text;
alter table public.etc_profiles add column if not exists joined_on date;
alter table public.etc_profiles add column if not exists recovery_email boolean not null default false;

do $$
begin
  if not exists (select 1 from pg_constraint where conname = 'etc_profiles_username_rules') then
    alter table public.etc_profiles add constraint etc_profiles_username_rules check (
      username is null or (
        length(username) between 3 and 20
        and username ~ '^[A-Za-z0-9._]+$'
        and username !~ '^\.' and username !~ '\.$' and position('..' in username) = 0
        and username_key = lower(username)
      )
    );
  end if;
  if not exists (select 1 from pg_constraint where conname = 'etc_profiles_replay_id_rules') then
    alter table public.etc_profiles add constraint etc_profiles_replay_id_rules check (replay_id is null or replay_id ~ '^[0-9]{11}$');
  end if;
end $$;

create unique index if not exists etc_profiles_username_key on public.etc_profiles (username_key);
create unique index if not exists etc_profiles_replay_id on public.etc_profiles (replay_id);

-- names kept back for REPLAY itself (the app's UsernameRules holds the same list)
create table if not exists public.etc_reserved_usernames (username_key text primary key);
insert into public.etc_reserved_usernames (username_key) values
  ('replay'), ('etc'), ('etclabs'), ('etc_labs'), ('etcofficials'), ('admin'), ('administrator'), ('root'), ('support'),
  ('help'), ('system'), ('moderator'), ('official'), ('null'), ('undefined'), ('me'), ('you'), ('settings'), ('account')
on conflict do nothing;

create table if not exists public.etc_recovery_codes (
  id bigserial primary key,
  user_id uuid not null references auth.users (id) on delete cascade,
  code_hash text not null,
  used_at timestamptz,
  created_at timestamptz not null default now()
);
create index if not exists etc_recovery_codes_user on public.etc_recovery_codes (user_id);

create table if not exists public.etc_auth_attempts (
  id bigserial primary key,
  username_key text not null,
  kind text not null check (kind in ('login', 'recover')),
  succeeded boolean not null,
  at timestamptz not null default now()
);
create index if not exists etc_auth_attempts_recent on public.etc_auth_attempts (username_key, kind, at desc);

alter table public.etc_reserved_usernames enable row level security;
alter table public.etc_recovery_codes enable row level security;
alter table public.etc_recovery_codes force row level security;
alter table public.etc_auth_attempts enable row level security;
alter table public.etc_auth_attempts force row level security;
-- no policies: no client can read or write these; only the Edge Functions (service role) and the functions below do
revoke all on public.etc_reserved_usernames, public.etc_recovery_codes, public.etc_auth_attempts from anon, authenticated;

-- the profile row now carries the username and REPLAY ID the sign-up gave, from the new user's metadata
create or replace function public.etc_handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.etc_profiles (user_id, display_name, avatar_url, email, username, username_key, replay_id, joined_on)
  values (
    new.id,
    coalesce(new.raw_user_meta_data ->> 'username', new.raw_user_meta_data ->> 'full_name', new.raw_user_meta_data ->> 'name'),
    new.raw_user_meta_data ->> 'avatar_url',
    case when new.email like '%@users.replay.invalid' then null else new.email end,
    new.raw_user_meta_data ->> 'username',
    lower(new.raw_user_meta_data ->> 'username'),
    new.raw_user_meta_data ->> 'replay_id',
    coalesce((new.raw_user_meta_data ->> 'joined_on')::date, current_date)
  )
  on conflict (user_id) do nothing;
  return new;
end;
$$;

-- whether a username can be taken: anyone may ask (the sign-up page asks while it's typed); it answers nothing else
create or replace function public.etc_username_available(p_username text)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select length(trim(p_username)) between 3 and 20
    and trim(p_username) ~ '^[A-Za-z0-9._]+$'
    and trim(p_username) !~ '^\.' and trim(p_username) !~ '\.$' and position('..' in trim(p_username)) = 0
    and not exists (select 1 from public.etc_reserved_usernames r where r.username_key = lower(trim(p_username)))
    and not exists (select 1 from public.etc_profiles p where p.username_key = lower(trim(p_username)));
$$;

-- whether a REPLAY ID is free, for keeping the one a phone already made when it signs up
create or replace function public.etc_replay_id_free(p_replay_id text)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select p_replay_id ~ '^[0-9]{11}$' and not exists (select 1 from public.etc_profiles where replay_id = p_replay_id);
$$;

-- recovery codes: stored as bcrypt hashes, each usable once; service role only
create or replace function public.etc_set_recovery_codes(p_user uuid, p_codes text[])
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  delete from public.etc_recovery_codes where user_id = p_user;
  insert into public.etc_recovery_codes (user_id, code_hash)
  select p_user, extensions.crypt(upper(c), extensions.gen_salt('bf', 10)) from unnest(p_codes) as c;
end;
$$;

create or replace function public.etc_use_recovery_code(p_user uuid, p_code text)
returns boolean
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  hit bigint;
begin
  select id into hit from public.etc_recovery_codes
  where user_id = p_user and used_at is null and code_hash = extensions.crypt(upper(trim(p_code)), code_hash)
  limit 1;
  if hit is null then return false; end if;
  update public.etc_recovery_codes set used_at = now() where id = hit;
  return true;
end;
$$;

-- a username's recent failures of one kind, for rate limiting
create or replace function public.etc_recent_failures(p_username_key text, p_kind text, p_window interval)
returns integer
language sql
stable
security definer
set search_path = public
as $$
  select count(*)::integer from public.etc_auth_attempts
  where username_key = p_username_key and kind = p_kind and not succeeded and at > now() - p_window;
$$;

-- ends every session an account has (after a recovery); service role only
create or replace function public.etc_end_sessions(p_user uuid)
returns void
language sql
security definer
set search_path = ''
as $$
  delete from auth.sessions where user_id = p_user;
$$;

revoke all on function public.etc_end_sessions(uuid) from public, anon, authenticated;
revoke all on function public.etc_username_available(text) from public;
revoke all on function public.etc_replay_id_free(text) from public, anon, authenticated;
revoke all on function public.etc_set_recovery_codes(uuid, text[]) from public, anon, authenticated;
revoke all on function public.etc_use_recovery_code(uuid, text) from public, anon, authenticated;
revoke all on function public.etc_recent_failures(text, text, interval) from public, anon, authenticated;
grant execute on function public.etc_username_available(text) to anon, authenticated;

-- people can read their own profile row (username, REPLAY ID, join date) and nobody else's
drop policy if exists etc_profiles_read_own on public.etc_profiles;
create policy etc_profiles_read_own on public.etc_profiles for select to authenticated using (user_id = auth.uid());

-- REPLAY Cloud: reserved legacy profiles (ETC Labs addition)
--
-- A legacy profile is a listening total someone had in Mochy Music before REPLAY existed, restored once, by hand,
-- on ETC Labs' authority (for example "Kurox", 33 h 24 min in Mochy 8.5.2, from the profile screenshot the user
-- supplied). It's a single verified aggregate: no plays, songs or dates are made up from it.
--
-- How it's kept safe:
--   * the recovery code is never stored, only a bcrypt hash of it (pgcrypto, cost 12), written by the provisioning
--     script (supabase/provision/) which asks for the code at run time; the code is in no file, no app and no repo
--   * the code is checked here, on the server, by claim_legacy_profile(); the app only ever sends what the person types
--   * signed in only: the claim is bound to the Google-backed REPLAY Account that makes it, permanently (unique)
--   * single use: the hash is wiped the moment the claim succeeds, so the code can never match again
--   * rate limits: 5 tries an hour per account; and per profile, across every account, 5 wrong codes lock it for an
--     hour, doubling each time after that, and 20 lock it for good until ETC Labs resets it by hand
--   * every try, right or wrong, is written to legacy_claim_attempts, which no client can read or write
--   * nobody can read the table directly; people see only their own claimed record, through my_legacy_profile()

create extension if not exists pgcrypto with schema extensions;

create table if not exists public.legacy_profiles (
  id uuid primary key default gen_random_uuid(),
  username text not null check (length(username) between 1 and 40),
  source_app text not null,
  source_version text not null,
  listening_ms bigint not null check (listening_ms >= 0),
  evidence text not null,
  code_hash text,
  claimed_by uuid unique references auth.users (id) on delete set null,
  claimed_at timestamptz,
  failed_attempts integer not null default 0,
  locked_until timestamptz,
  locked boolean not null default false,
  created_at timestamptz not null default now()
);

create unique index if not exists legacy_profiles_username on public.legacy_profiles (lower(username));

create table if not exists public.legacy_claim_attempts (
  id bigserial primary key,
  username text not null,
  user_id uuid not null,
  succeeded boolean not null,
  reason text not null,
  at timestamptz not null default now()
);

create index if not exists legacy_claim_attempts_user on public.legacy_claim_attempts (user_id, at desc);

alter table public.legacy_profiles enable row level security;
alter table public.legacy_profiles force row level security;
alter table public.legacy_claim_attempts enable row level security;
alter table public.legacy_claim_attempts force row level security;
-- no policies: no client role can select, insert, update or delete either table; only the functions below touch them
revoke all on public.legacy_profiles from anon, authenticated;
revoke all on public.legacy_claim_attempts from anon, authenticated;

-- whether a name is a reserved legacy profile, and whether it's still waiting to be claimed (the app asks this before
-- asking for the code). Signed in only; it says nothing else about the profile.
create or replace function public.legacy_profile_status(p_username text)
returns jsonb
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  uid uuid := auth.uid();
  rec public.legacy_profiles%rowtype;
begin
  if uid is null then
    raise exception 'sign in first' using errcode = '28000';
  end if;
  select * into rec from public.legacy_profiles where lower(username) = lower(trim(p_username));
  if not found then
    return jsonb_build_object('reserved', false);
  end if;
  return jsonb_build_object(
    'reserved', true,
    'claimed', rec.claimed_by is not null,
    'yours', coalesce(rec.claimed_by = uid, false),
    'locked', rec.locked or coalesce(rec.locked_until > now(), false)
  );
end;
$$;

create or replace function public.claim_legacy_profile(p_username text, p_code text)
returns jsonb
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  uid uuid := auth.uid();
  name text := lower(trim(coalesce(p_username, '')));
  rec public.legacy_profiles%rowtype;
  recent integer;
  fails integer;
begin
  if uid is null then
    raise exception 'sign in first' using errcode = '28000';
  end if;

  select count(*) into recent from public.legacy_claim_attempts
  where user_id = uid and not succeeded and at > now() - interval '1 hour';
  if recent >= 5 then
    insert into public.legacy_claim_attempts (username, user_id, succeeded, reason) values (name, uid, false, 'rate_limited');
    return jsonb_build_object('ok', false, 'reason', 'rate_limited');
  end if;

  select * into rec from public.legacy_profiles where lower(username) = name for update;
  if not found then
    insert into public.legacy_claim_attempts (username, user_id, succeeded, reason) values (name, uid, false, 'not_reserved');
    return jsonb_build_object('ok', false, 'reason', 'not_reserved');
  end if;

  if rec.claimed_by is not null then
    if rec.claimed_by = uid then
      return jsonb_build_object('ok', true, 'profile', public.legacy_profile_json(rec));
    end if;
    insert into public.legacy_claim_attempts (username, user_id, succeeded, reason) values (name, uid, false, 'already_claimed');
    return jsonb_build_object('ok', false, 'reason', 'already_claimed');
  end if;

  if exists (select 1 from public.legacy_profiles where claimed_by = uid) then
    insert into public.legacy_claim_attempts (username, user_id, succeeded, reason) values (name, uid, false, 'account_has_one');
    return jsonb_build_object('ok', false, 'reason', 'account_has_one');
  end if;

  if rec.locked or (rec.locked_until is not null and rec.locked_until > now()) then
    insert into public.legacy_claim_attempts (username, user_id, succeeded, reason) values (name, uid, false, 'locked');
    return jsonb_build_object('ok', false, 'reason', 'locked');
  end if;

  if rec.code_hash is not null and length(coalesce(p_code, '')) between 4 and 64
     and rec.code_hash = extensions.crypt(p_code, rec.code_hash) then
    update public.legacy_profiles
    set claimed_by = uid, claimed_at = now(), code_hash = null, failed_attempts = 0, locked_until = null
    where id = rec.id
    returning * into rec;
    insert into public.legacy_claim_attempts (username, user_id, succeeded, reason) values (name, uid, true, 'claimed');
    return jsonb_build_object('ok', true, 'profile', public.legacy_profile_json(rec));
  end if;

  fails := rec.failed_attempts + 1;
  update public.legacy_profiles
  set failed_attempts = fails,
      locked_until = case when fails >= 5 then now() + interval '1 hour' * power(2, least(fails - 5, 8)) else locked_until end,
      locked = fails >= 20
  where id = rec.id;
  insert into public.legacy_claim_attempts (username, user_id, succeeded, reason) values (name, uid, false, 'wrong_code');
  return jsonb_build_object('ok', false, 'reason', 'wrong_code');
end;
$$;

-- the parts of a claimed profile its owner sees
create or replace function public.legacy_profile_json(rec public.legacy_profiles)
returns jsonb
language sql
immutable
as $$
  select jsonb_build_object(
    'username', rec.username,
    'source_app', rec.source_app,
    'source_version', rec.source_version,
    'listening_ms', rec.listening_ms,
    'claimed_at', rec.claimed_at
  );
$$;

-- the signed-in person's claimed legacy profile, or null; a new phone signing in to the same account gets it back here
create or replace function public.my_legacy_profile()
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
  select public.legacy_profile_json(p) from public.legacy_profiles p where p.claimed_by = auth.uid();
$$;

-- everything this account has listened to: REPLAY's synced plays plus a claimed legacy total, for the account page
create or replace function public.etc_my_listening_total()
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
  select jsonb_build_object(
    'replay_ms', coalesce((select sum(play_ms) from public.etc_listening_history where user_id = auth.uid()), 0),
    'legacy_ms', coalesce((select listening_ms from public.legacy_profiles where claimed_by = auth.uid()), 0)
  );
$$;

revoke all on function public.legacy_profile_status(text) from public, anon;
revoke all on function public.claim_legacy_profile(text, text) from public, anon;
revoke all on function public.legacy_profile_json(public.legacy_profiles) from public, anon, authenticated;
revoke all on function public.my_legacy_profile() from public, anon;
revoke all on function public.etc_my_listening_total() from public, anon;
grant execute on function public.legacy_profile_status(text) to authenticated;
grant execute on function public.claim_legacy_profile(text, text) to authenticated;
grant execute on function public.my_legacy_profile() to authenticated;
grant execute on function public.etc_my_listening_total() to authenticated;

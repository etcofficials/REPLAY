-- ETC Account hardening (ETC Labs addition)
--
-- Two gaps found in review, before the first deployment:
--   1. The blanket RLS grant let a signed-in user UPDATE any column of their own etc_profiles row through the REST API,
--      so they could rewrite their permanent REPLAY ID, or switch to a reserved username (the check constraint can't
--      see the reserved list). Now the app may update only the columns it actually writes.
--   2. The new-user trigger took the username and REPLAY ID from user_metadata, which anyone can set by calling
--      Supabase's public /auth/v1/signup directly, skipping account-register's checks. Now they come only from
--      app_metadata, which only the service role (account-register) can write. A direct sign-up gets a profile row
--      without a username or REPLAY ID, which the app treats as an incomplete account.

-- 1. column-level updates only: cloud_sync_enabled (the sync switch) and updated_at, plus the cosmetic display fields
revoke update on public.etc_profiles from authenticated;
grant update (display_name, avatar_url, cloud_sync_enabled, updated_at) on public.etc_profiles to authenticated;

-- belt and braces: a username stored by anyone must not be a reserved one
create or replace function public.etc_profiles_guard()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  if new.username_key is not null
     and (tg_op = 'INSERT' or new.username_key is distinct from old.username_key)
     and exists (select 1 from public.etc_reserved_usernames r where r.username_key = new.username_key) then
    raise exception 'username_reserved' using errcode = '23514';
  end if;
  -- the REPLAY ID never changes once set
  if tg_op = 'UPDATE' and old.replay_id is not null and new.replay_id is distinct from old.replay_id then
    raise exception 'replay_id_permanent' using errcode = '23514';
  end if;
  return new;
end;
$$;

drop trigger if exists etc_profiles_guard on public.etc_profiles;
create trigger etc_profiles_guard before insert or update on public.etc_profiles
  for each row execute function public.etc_profiles_guard();

-- 2. the username, REPLAY ID and join date come from app_metadata (service role only), never user_metadata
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
    new.raw_app_meta_data ->> 'username',
    null,
    case when new.email like '%@users.replay.invalid' then null else new.email end,
    new.raw_app_meta_data ->> 'username',
    lower(new.raw_app_meta_data ->> 'username'),
    new.raw_app_meta_data ->> 'replay_id',
    coalesce((new.raw_app_meta_data ->> 'joined_on')::date, current_date)
  )
  on conflict (user_id) do nothing;
  return new;
end;
$$;

revoke all on function public.etc_profiles_guard() from public, anon, authenticated;
revoke all on function public.etc_handle_new_user() from public, anon, authenticated;

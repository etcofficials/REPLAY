-- REPLAY (ETC Labs, GPL-3.0): why a username can or can't be had, not just whether.
--
-- etc_username_available() answers yes or no, so the app had to show one message for a name kept for REPLAY itself
-- and a name someone already has, and couldn't offer "sign in instead" for the second. This answers which:
--   'invalid'   it breaks the username rules
--   'reserved'  it's kept for REPLAY and ETC Labs (etc_reserved_usernames)
--   'taken'     an account already has it
--   'available' it can be registered
-- It tells nothing that etc_username_available() didn't already (whether an account has the name), plus whether the
-- name is on the reserved list, which is public in the app's source anyway. account-register uses it too, so a
-- reserved name is refused as reserved, not as taken.

create or replace function public.etc_username_status(p_username text)
returns text
language sql
stable
security definer
set search_path = ''
as $$
  select case
    when p_username is null
      or length(trim(p_username)) not between 3 and 20
      or trim(p_username) !~ '^[A-Za-z0-9._]+$'
      or trim(p_username) ~ '^\.' or trim(p_username) ~ '\.$' or position('..' in trim(p_username)) > 0
      then 'invalid'
    when exists (select 1 from public.etc_reserved_usernames r where r.username_key = lower(trim(p_username)))
      then 'reserved'
    when exists (select 1 from public.etc_profiles p where p.username_key = lower(trim(p_username)))
      then 'taken'
    else 'available'
  end;
$$;

revoke all on function public.etc_username_status(text) from public;
grant execute on function public.etc_username_status(text) to anon, authenticated, service_role;

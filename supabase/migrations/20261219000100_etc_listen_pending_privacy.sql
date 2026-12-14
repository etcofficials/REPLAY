-- REPLAY Listen Together: someone waiting for the host's approval learns only that they're waiting, not what's
-- playing or who else is listening (found by tools/etc/test_listen_live.py). ETC Labs addition.
create or replace function public.etc_listen_state(p_session uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  mine text;
begin
  select status into mine from public.etc_listen_members where session_id = p_session and user_id = auth.uid();
  if mine = 'pending' then
    update public.etc_listen_members set last_seen = now() where session_id = p_session and user_id = auth.uid();
    return jsonb_build_object('session_id', p_session,
      'status', (select status from public.etc_listen_sessions where id = p_session),
      'my_status', 'pending');
  end if;
  if mine is distinct from 'joined' then
    return jsonb_build_object('session_id', p_session, 'status', 'gone');
  end if;
  update public.etc_listen_members set last_seen = now() where session_id = p_session and user_id = auth.uid();
  return public.etc_listen_view(p_session) || jsonb_build_object('my_status', 'joined');
end;
$$;

revoke all on function public.etc_listen_state(uuid) from public, anon;
grant execute on function public.etc_listen_state(uuid) to authenticated;

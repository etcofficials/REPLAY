-- REPLAY Blend: etc_blend_generate again, with its PL/pgSQL variables renamed (v_score, v_total, ...). The first
-- version's "score" clashed with the scratch table's score column ("column reference is ambiguous").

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
  v_score integer;
  v_common jsonb;
  v_shared integer;
  v_total integer;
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
  v_score := round(100 * sqrt(least(1, 0.7 * artist_sim + 0.3 * song_sim)))::integer;
  select coalesce(jsonb_agg(name order by w desc), '[]'::jsonb) into v_common from (
    select min(name) as name, sum(w) as w from pg_temp.blend_artists group by artist_key having count(distinct user_id) >= 2
    order by sum(w) desc limit 8
  ) c;
  select count(*) into v_shared from public.etc_blend_tracks where blend_id = p_blend and reason = 'shared';
  select count(*) into v_total from public.etc_blend_tracks where blend_id = p_blend;

  update public.etc_blends set
    generated_at = now(),
    generated_from = fingerprint,
    updated_at = now(),
    compatibility = jsonb_build_object(
      'score', v_score,
      'artist_overlap', round(artist_sim * 100),
      'song_overlap', round(song_sim * 100),
      'common_artists', v_common,
      'shared_songs', v_shared,
      'tracks', v_total,
      'members_with_taste', tasted,
      'basis', 'How much your top artists (70%) and top songs (30%) overlap, from what each of you plays and likes in REPLAY. A rough guide, not a measurement.'
    )
  where id = p_blend;
  perform public.etc_blend_log(p_blend, 'refreshed', public.etc_my_blend_name(), v_total::text);
  return jsonb_build_object('status', 'generated', 'tracks', v_total, 'score', score);
end;
$$;

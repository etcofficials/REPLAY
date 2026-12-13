-- Pin the search path of the one helper that had none (Supabase security advisor: function_search_path_mutable).
-- It only builds JSON from its argument, so an empty search path changes nothing it does.
alter function public.legacy_profile_json(public.legacy_profiles) set search_path = '';

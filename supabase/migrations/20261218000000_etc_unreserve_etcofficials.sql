-- REPLAY (ETC Labs, GPL-3.0): "etcofficials" is no longer reserved, so ETC Labs can register it as its own account.
-- Once registered it's taken like any other name (the unique username index), which protects it from then on. The other
-- reserved names (replay, etc, etclabs, etc_labs, admin and the rest) stay reserved.
delete from public.etc_reserved_usernames where username_key = 'etcofficials';

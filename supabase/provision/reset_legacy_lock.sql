-- reset_legacy_lock.sql (ETC Labs addition)
-- Lifts the lock on a legacy profile after too many wrong codes, once ETC Labs has checked who was trying.
-- Run in the Supabase SQL editor with the profile's name in place of the placeholder. It doesn't change the code;
-- to issue a new one, delete the row (only while unclaimed) and provision it again.

update public.legacy_profiles
set failed_attempts = 0, locked_until = null, locked = false
where lower(username) = lower('USERNAME-HERE') and claimed_by is null;

-- what happened, newest first
select at, user_id, succeeded, reason
from public.legacy_claim_attempts
where username = lower('USERNAME-HERE')
order by at desc
limit 50;

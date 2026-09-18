-- V9__enable_rls.sql looped over every table with a society_id column and force-enabled
-- row level security, gated on the session variable app.current_society_id.
--
-- invite_tokens is looked up by its random, unique token_hash during registration
-- (POST /api/admin/register, POST /api/residents/register) — endpoints that are
-- deliberately public, before the caller has authenticated into any society. At that
-- point app.current_society_id has never been set on the connection, so the RLS policy
-- silently filtered the SELECT down to zero rows and every invite lookup failed with
-- "Invalid invite token" regardless of whether the token was valid.
--
-- The token_hash uniqueness + expiry + used-flag checks in
-- RegistrationService.validateInviteToken() are the actual access control for this
-- table (the same reasoning that already excluded `societies` itself from the V9 loop),
-- so RLS is dropped here rather than working around it with a chicken-and-egg tenant
-- context.
ALTER TABLE invite_tokens NO FORCE ROW LEVEL SECURITY;
ALTER TABLE invite_tokens DISABLE ROW LEVEL SECURITY;

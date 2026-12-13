-- =============================================
-- V28: One email = one account across the whole platform, compared lower-cased.
-- Login, OTP and password reset look an email up across every society, so two
-- accounts with one email (in two societies, or an admin and a resident) made
-- every sign-in for it fail.
-- =============================================

-- Flyway runs as the table owner, and FORCE ROW LEVEL SECURITY applies to owners
-- too: without this the check below would see no rows and pass on any data.
SET LOCAL app.rls_bypass = 'on';

-- 1. Stop, with the list, if any email (trimmed, any case) is used twice across
--    residents and admins together. Fix those by hand, then run the migration again.
DO $$
DECLARE
    duplicates TEXT;
BEGIN
    SELECT string_agg(format('%s (%s accounts: %s)', email, n, accounts), '; ' ORDER BY email)
      INTO duplicates
      FROM (
            SELECT lower(trim(email)) AS email,
                   count(*) AS n,
                   string_agg(kind || ' ' || id, ', ' ORDER BY kind, id) AS accounts
              FROM (SELECT 'resident' AS kind, id::text AS id, email FROM residents
                    UNION ALL
                    SELECT 'admin', id::text, email FROM admins) AS everyone
             GROUP BY lower(trim(email))
            HAVING count(*) > 1
           ) AS d;
    IF duplicates IS NOT NULL THEN
        RAISE EXCEPTION 'V28 stopped: these emails belong to more than one account (case-insensitive, residents and admins together). Give each account its own email, then run the migration again: %', duplicates;
    END IF;
END $$;

-- 2. Store every email the way the application now compares it.
UPDATE residents SET email = lower(trim(email)) WHERE email <> lower(trim(email));
UPDATE admins SET email = lower(trim(email)) WHERE email <> lower(trim(email));
UPDATE invite_tokens SET email = lower(trim(email)) WHERE email <> lower(trim(email));

-- 3. Unique per table on lower(email). Across the two tables, registration checks in code.
CREATE UNIQUE INDEX residents_lower_email_key ON residents (lower(email));
CREATE UNIQUE INDEX admins_lower_email_key ON admins (lower(email));

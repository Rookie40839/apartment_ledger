-- Rebuilds tenant isolation for every table that has a society_id column.
--
-- V9 created policies that compared society_id::text with app.current_society_id, but nothing
-- ever set that setting on a connection, and the application connected with a role that
-- bypasses RLS, so the policies were never exercised. From this migration on the application
-- stamps two session settings on each connection (TenantAwareDataSource):
--   app.current_society_id - the caller's society, or '' when none
--   app.rls_bypass         - 'on' only inside @SystemScope code (login, registration, webhooks)
-- Fail closed: with neither, no rows are visible and no rows can be written.
--
-- The application must connect as a role that is NOT a superuser and does not have BYPASSRLS
-- (see docs/deployment.md). FORCE ROW LEVEL SECURITY makes the policies apply to the table
-- owner too. societies and invite_tokens stay exempt, as before (V9, V17).
DO $$
DECLARE t text;
BEGIN
    FOR t IN
        SELECT c.table_name
        FROM information_schema.columns c
        JOIN information_schema.tables tb
          ON tb.table_schema = c.table_schema AND tb.table_name = c.table_name
        WHERE c.column_name = 'society_id'
          AND c.table_schema = 'public'
          AND tb.table_type = 'BASE TABLE'
          AND c.table_name NOT IN ('societies', 'invite_tokens')
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('DROP POLICY IF EXISTS tenant_isolation_policy ON %I', t);
        EXECUTE format($p$CREATE POLICY tenant_isolation_policy ON %I
            USING (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
                   OR current_setting('app.rls_bypass', true) = 'on')
            WITH CHECK (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
                   OR current_setting('app.rls_bypass', true) = 'on')$p$, t);
    END LOOP;
END $$;

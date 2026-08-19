-- Enable RLS on all tables that have society_id

DO $$ 
DECLARE 
    t_name text;
BEGIN
    FOR t_name IN 
        SELECT table_name 
        FROM information_schema.columns 
        WHERE column_name = 'society_id' 
        AND table_schema = 'public' 
        AND table_name != 'societies'
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t_name);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t_name);
        
        -- Create a policy that checks the session variable 'app.current_society_id'
        -- If the variable is not set, it defaults to NULL, and the policy will deny access.
        -- For superusers or admin roles, we might want to allow everything, but here we enforce it strictly.
        EXECUTE format('
            CREATE POLICY tenant_isolation_policy ON %I 
            USING (society_id::text = current_setting(''app.current_society_id'', true))
        ', t_name);
    END LOOP;
END $$;

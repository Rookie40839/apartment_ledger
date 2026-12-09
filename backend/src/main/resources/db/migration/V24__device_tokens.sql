-- Push notification (FCM) registration tokens, one row per installed app.
-- A token is unique: if a phone is handed to someone else and they sign in, the row is
-- reassigned to the new user instead of duplicated.
CREATE TABLE device_tokens (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id  UUID         NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    user_id     UUID         NOT NULL,
    user_type   VARCHAR(10)  NOT NULL,
    token       VARCHAR(512) NOT NULL UNIQUE,
    platform    VARCHAR(20)  NOT NULL DEFAULT 'ANDROID',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT dt_user_type_check CHECK (user_type IN ('RESIDENT', 'ADMIN'))
);

CREATE INDEX dt_user_idx ON device_tokens (user_id);
CREATE INDEX dt_society_idx ON device_tokens (society_id);

-- Same tenant isolation as every other society table (see V23).
ALTER TABLE device_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE device_tokens FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON device_tokens
    USING (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on')
    WITH CHECK (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on');

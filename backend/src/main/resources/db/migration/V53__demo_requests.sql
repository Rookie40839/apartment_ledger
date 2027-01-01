-- "Book a demo" enquiries from the public website. They belong to no society: only the platform
-- team reads them.
CREATE TABLE demo_requests (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    name         VARCHAR(100) NOT NULL,
    mobile       VARCHAR(20)  NOT NULL,
    society_name VARCHAR(150) NOT NULL,
    city         VARCHAR(80)  NOT NULL,
    flat_count   INTEGER      NOT NULL CHECK (flat_count BETWEEN 1 AND 20000),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_demo_requests_created ON demo_requests (created_at DESC);

-- Names and phone numbers of people outside every society, so no tenant may see a row:
-- only @SystemScope code (app.rls_bypass) reads or writes here.
ALTER TABLE demo_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE demo_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY demo_requests_system_policy ON demo_requests
    USING (current_setting('app.rls_bypass', true) = 'on')
    WITH CHECK (current_setting('app.rls_bypass', true) = 'on');

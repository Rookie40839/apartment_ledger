-- DS2: house ads managed by platform admins (no ad network).
-- society_id NULL means the ad is shown to every society.
CREATE TABLE ads (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id    UUID         NULL REFERENCES societies(id) ON DELETE CASCADE,
    title         VARCHAR(80)  NOT NULL,
    body          VARCHAR(200),
    image_s3_key  VARCHAR(255),
    link_url      VARCHAR(500) NOT NULL CHECK (link_url LIKE 'https://%'),
    placement     VARCHAR(10)  NOT NULL CHECK (placement IN ('TOP', 'BOTTOM')),
    starts_on     DATE         NOT NULL,
    ends_on       DATE         NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    weight        INTEGER      NOT NULL DEFAULT 1 CHECK (weight BETWEEN 1 AND 100),
    created_by    UUID         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (ends_on >= starts_on)
);

CREATE INDEX idx_ads_lookup ON ads (placement, starts_on, ends_on) WHERE active;
CREATE INDEX idx_ads_society ON ads (society_id);

-- Row level security. Unlike V23's tenant_isolation_policy, a row with no society is visible
-- to every tenant (a global ad). Writes still need the tenant's own society, or app.rls_bypass
-- (@SystemScope), which is how platform admins create global ads. The policy has its own name
-- so a V23-style loop that rebuilds tenant_isolation_policy cannot drop the global clause; such
-- a loop would only add the standard policy beside it, and permissive policies are OR'ed.
ALTER TABLE ads ENABLE ROW LEVEL SECURITY;
ALTER TABLE ads FORCE ROW LEVEL SECURITY;
CREATE POLICY ads_visibility_policy ON ads
    USING (society_id IS NULL
           OR society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on')
    WITH CHECK (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
                OR current_setting('app.rls_bypass', true) = 'on');

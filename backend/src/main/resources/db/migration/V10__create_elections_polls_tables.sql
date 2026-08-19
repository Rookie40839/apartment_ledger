-- =============================================
-- V10: Elections and Polls
-- =============================================

CREATE TABLE elections (
    id                      UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id              UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    title                   VARCHAR(200)    NOT NULL,
    description             TEXT            NULL,
    nomination_start_date   TIMESTAMPTZ     NULL,
    nomination_end_date     TIMESTAMPTZ     NULL,
    voting_start_date       TIMESTAMPTZ     NULL,
    voting_end_date         TIMESTAMPTZ     NULL,
    status                  VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
    created_by              UUID            NOT NULL REFERENCES admins(id),
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE TABLE election_positions (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    election_id     UUID            NOT NULL REFERENCES elections(id) ON DELETE CASCADE,
    title           VARCHAR(100)    NOT NULL,
    description     TEXT            NULL,
    max_winners     INTEGER         NOT NULL DEFAULT 1
);

CREATE TABLE nominations (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    election_id     UUID            NOT NULL REFERENCES elections(id) ON DELETE CASCADE,
    position_id     UUID            NOT NULL REFERENCES election_positions(id) ON DELETE CASCADE,
    candidate_id    UUID            NOT NULL REFERENCES residents(id) ON DELETE CASCADE,
    manifesto       TEXT            NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    vote_count      INTEGER         NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE TABLE election_votes (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    election_id     UUID            NOT NULL REFERENCES elections(id) ON DELETE CASCADE,
    position_id     UUID            NOT NULL REFERENCES election_positions(id) ON DELETE CASCADE,
    nomination_id   UUID            NOT NULL REFERENCES nominations(id) ON DELETE CASCADE,
    resident_id     UUID            NOT NULL REFERENCES residents(id) ON DELETE CASCADE,
    voted_at        TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE TABLE polls (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    title           VARCHAR(200)    NOT NULL,
    description     TEXT            NULL,
    is_anonymous    BOOLEAN         NOT NULL DEFAULT FALSE,
    status          VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_by      UUID            NOT NULL REFERENCES admins(id),
    expires_at      TIMESTAMPTZ     NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE TABLE poll_options (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    poll_id         UUID            NOT NULL REFERENCES polls(id) ON DELETE CASCADE,
    text            VARCHAR(200)    NOT NULL,
    vote_count      INTEGER         NOT NULL DEFAULT 0
);

CREATE TABLE poll_votes (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    poll_id         UUID            NOT NULL REFERENCES polls(id) ON DELETE CASCADE,
    option_id       UUID            NOT NULL REFERENCES poll_options(id) ON DELETE CASCADE,
    resident_id     UUID            NOT NULL REFERENCES residents(id) ON DELETE CASCADE,
    voted_at        TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

-- RLS for tables with society_id
ALTER TABLE elections ENABLE ROW LEVEL SECURITY;
ALTER TABLE elections FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON elections USING (society_id::text = current_setting('app.current_society_id', true));

ALTER TABLE polls ENABLE ROW LEVEL SECURITY;
ALTER TABLE polls FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON polls USING (society_id::text = current_setting('app.current_society_id', true));

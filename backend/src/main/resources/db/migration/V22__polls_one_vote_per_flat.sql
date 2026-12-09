-- Anonymous polls, one ballot per flat.
-- V16 dropped the original polls tables, so they are created again here in their final shape.
-- A ballot row records that a flat voted; the choice is only counted in poll_options.vote_count,
-- never linked to a flat or resident, so results are anonymous.

CREATE TABLE polls (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id   UUID         NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    title        VARCHAR(200) NOT NULL,
    description  TEXT         NULL,
    is_anonymous BOOLEAN      NOT NULL DEFAULT TRUE,
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_by   UUID         NOT NULL REFERENCES admins(id),
    expires_at   TIMESTAMPTZ  NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_poll_status CHECK (status IN ('ACTIVE', 'CLOSED'))
);
CREATE INDEX idx_polls_society ON polls (society_id, created_at DESC);

CREATE TABLE poll_options (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    poll_id     UUID         NOT NULL REFERENCES polls(id) ON DELETE CASCADE,
    text        VARCHAR(200) NOT NULL,
    sort_order  INTEGER      NOT NULL DEFAULT 0,
    vote_count  INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT chk_poll_option_votes CHECK (vote_count >= 0)
);
CREATE INDEX idx_poll_options_poll ON poll_options (poll_id, sort_order);

CREATE TABLE poll_ballots (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id  UUID        NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    poll_id     UUID        NOT NULL REFERENCES polls(id) ON DELETE CASCADE,
    flat_id     UUID        NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    voted_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_poll_ballot_flat UNIQUE (poll_id, flat_id)
);

ALTER TABLE polls ENABLE ROW LEVEL SECURITY;
ALTER TABLE polls FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON polls
    USING (society_id::text = current_setting('app.current_society_id', true));

ALTER TABLE poll_ballots ENABLE ROW LEVEL SECURITY;
ALTER TABLE poll_ballots FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON poll_ballots
    USING (society_id::text = current_setting('app.current_society_id', true));

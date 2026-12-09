-- Polls: one ballot per flat. The choice itself is only counted (poll_options.vote_count),
-- never linked to a flat or resident, so results are anonymous.
CREATE TABLE poll_ballots (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id  UUID        NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    poll_id     UUID        NOT NULL REFERENCES polls(id) ON DELETE CASCADE,
    flat_id     UUID        NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    voted_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_poll_ballot_flat UNIQUE (poll_id, flat_id)
);

ALTER TABLE poll_ballots ENABLE ROW LEVEL SECURITY;
ALTER TABLE poll_ballots FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON poll_ballots
    USING (society_id::text = current_setting('app.current_society_id', true));

ALTER TABLE poll_options ADD CONSTRAINT chk_poll_option_votes CHECK (vote_count >= 0);
ALTER TABLE polls ADD CONSTRAINT chk_poll_status CHECK (status IN ('ACTIVE', 'CLOSED'));
ALTER TABLE poll_options ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0;

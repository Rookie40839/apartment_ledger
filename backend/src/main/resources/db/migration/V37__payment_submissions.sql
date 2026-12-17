-- V2: one bank transfer (one UTR) can pay several bills of one flat. The submission is the transfer;
-- each bill it pays keeps its own payments row, so ledger entries and receipts stay one per bill.

-- Flyway runs as the table owner, and FORCE ROW LEVEL SECURITY applies to owners too: without this
-- the backfill below would silently see no rows (see V27).
SET LOCAL app.rls_bypass = 'on';

CREATE TABLE payment_submissions (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID         NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_id         UUID         NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    utr             VARCHAR(200) NOT NULL,
    utr_normalized  VARCHAR(40)  NOT NULL,
    payment_method  VARCHAR(20)  NOT NULL,
    payment_date    DATE         NOT NULL,
    total_paise     BIGINT       NOT NULL CHECK (total_paise > 0),
    status          VARCHAR(20)  NOT NULL DEFAULT 'SUBMITTED'
                    CHECK (status IN ('SUBMITTED', 'CONFIRMED', 'FAILED')),
    note            TEXT         NULL,
    review_note     VARCHAR(500) NULL,
    submitted_by    UUID         NOT NULL,
    submitted_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reviewed_by     UUID         NULL,
    reviewed_at     TIMESTAMPTZ  NULL
);

ALTER TABLE payment_submissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment_submissions FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON payment_submissions
    USING (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on')
    WITH CHECK (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
                OR current_setting('app.rls_bypass', true) = 'on');

ALTER TABLE payments ADD COLUMN submission_id UUID NULL REFERENCES payment_submissions(id);

-- Every payment a resident submitted so far was its own transfer. The submission takes the
-- payment's id, so a payment id an app already holds still names the right submission.
INSERT INTO payment_submissions (id, society_id, flat_id, utr, utr_normalized, payment_method, payment_date,
                                 total_paise, status, note, review_note, submitted_by, submitted_at,
                                 reviewed_by, reviewed_at)
SELECT id, society_id, flat_id, COALESCE(reference_id, utr_normalized), utr_normalized, payment_method, payment_date,
       amount_paise, status, notes, review_note, submitted_by, COALESCE(submitted_at, created_at),
       reviewed_by, reviewed_at
  FROM payments
 WHERE utr_normalized IS NOT NULL AND submitted_by IS NOT NULL AND status IN ('SUBMITTED', 'CONFIRMED', 'FAILED');

UPDATE payments p SET submission_id = s.id FROM payment_submissions s WHERE s.id = p.id;

-- One UTR is claimed once per society. A rejected (FAILED) one may be submitted again.
CREATE UNIQUE INDEX payment_submissions_society_utr_key ON payment_submissions (society_id, utr_normalized)
    WHERE status IN ('SUBMITTED', 'CONFIRMED');
CREATE INDEX payment_submissions_waiting_idx ON payment_submissions (society_id, submitted_at)
    WHERE status = 'SUBMITTED';

-- The rows of one submission share its UTR; a payment on its own still may not reuse one.
DROP INDEX payments_society_utr_key;
CREATE UNIQUE INDEX payments_society_utr_key ON payments (society_id, utr_normalized)
    WHERE submission_id IS NULL AND status IN ('SUBMITTED', 'CONFIRMED', 'FLAGGED') AND utr_normalized IS NOT NULL;
CREATE INDEX payments_submission_id_idx ON payments (submission_id);

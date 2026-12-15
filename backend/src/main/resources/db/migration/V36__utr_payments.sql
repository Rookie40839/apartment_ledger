-- B2: residents pay the society directly and submit the bank reference (UTR); an admin confirms it.

-- 1. Where residents send the money. One row per society.
CREATE TABLE society_payment_details (
    society_id          UUID         PRIMARY KEY REFERENCES societies(id) ON DELETE CASCADE,
    upi_vpa             VARCHAR(321),
    payee_name          VARCHAR(100),
    bank_account_name   VARCHAR(100),
    bank_account_number VARCHAR(18),
    ifsc                VARCHAR(11),
    bank_name           VARCHAR(100),
    upi_qr_s3_key       VARCHAR(500),
    updated_by          UUID         NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);

ALTER TABLE society_payment_details ENABLE ROW LEVEL SECURITY;
ALTER TABLE society_payment_details FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON society_payment_details
    USING (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on')
    WITH CHECK (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
                OR current_setting('app.rls_bypass', true) = 'on');

-- 2. SUBMITTED: a resident says they paid. Nothing is on the ledger until it is CONFIRMED.
ALTER TABLE payments DROP CONSTRAINT payments_status_check;
ALTER TABLE payments ADD CONSTRAINT payments_status_check
    CHECK (status IN ('PENDING', 'SUBMITTED', 'CONFIRMED', 'FAILED', 'FLAGGED'));
ALTER TABLE payments
    ADD COLUMN submitted_by   UUID         NULL,
    ADD COLUMN submitted_at   TIMESTAMPTZ  NULL,
    ADD COLUMN reviewed_by    UUID         NULL,
    ADD COLUMN reviewed_at    TIMESTAMPTZ  NULL,
    ADD COLUMN review_note    VARCHAR(500) NULL,
    ADD COLUMN utr_normalized VARCHAR(40)  NULL;

-- One UTR is claimed once per society. A rejected (FAILED) one may be submitted again.
CREATE UNIQUE INDEX payments_society_utr_key ON payments (society_id, utr_normalized)
    WHERE status IN ('SUBMITTED', 'CONFIRMED', 'FLAGGED') AND utr_normalized IS NOT NULL;
CREATE INDEX payments_submitted_idx ON payments (society_id, submitted_at) WHERE status = 'SUBMITTED';

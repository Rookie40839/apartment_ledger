-- W4: dues the committee gives up on get their own action, so the bill and the ledger agree. Until now
-- they were written off with a manual journal, which left the bill unpaid and collecting late fees.

-- 1. Ledger: WRITE_OFF is an expense account ("Dues written off" in the income and expenditure report).
ALTER TABLE ledger_entries DROP CONSTRAINT le_account_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_account_type_check
    CHECK (account_type IN ('ACCOUNTS_RECEIVABLE', 'MAINTENANCE_INCOME', 'EXPENSE', 'BANK', 'LATE_FEE',
                            'SPECIAL_CHARGE', 'MANUAL', 'RESIDENT_ADVANCE', 'WRITE_OFF'));
ALTER TABLE ledger_entries DROP CONSTRAINT le_reference_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_reference_type_check
    CHECK (reference_type IN ('BILL', 'BILL_VOID', 'PAYMENT', 'EXPENSE', 'JOURNAL', 'REVERSAL', 'LATE_FEE_WAIVER',
                              'ADVANCE', 'ADVANCE_APPLIED', 'REFUND', 'WRITE_OFF', 'WRITE_OFF_REVERSAL'));

-- 2. Bills: what a flat owes is total - paid - written off.
ALTER TABLE bills ADD COLUMN written_off_paise BIGINT NOT NULL DEFAULT 0 CHECK (written_off_paise >= 0);
ALTER TABLE bills DROP CONSTRAINT bills_status_check;
ALTER TABLE bills ADD CONSTRAINT bills_status_check
    CHECK (status IN ('PENDING', 'PAID', 'PARTIALLY_PAID', 'OVERDUE', 'VOID', 'WRITTEN_OFF'));

-- 3. Who wrote off what, and why. Never deleted: a reversal is recorded on the row.
CREATE TABLE bill_write_offs (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID         NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    bill_id         UUID         NOT NULL REFERENCES bills(id),
    apt_code        VARCHAR(12)  NOT NULL,
    amount_paise    BIGINT       NOT NULL CHECK (amount_paise > 0),
    reason          VARCHAR(500) NOT NULL,
    written_off_by  UUID         NOT NULL REFERENCES admins(id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reversed_by     UUID         NULL REFERENCES admins(id),
    reversed_at     TIMESTAMPTZ  NULL,
    reversal_reason VARCHAR(500) NULL
);
CREATE INDEX bill_write_offs_bill_idx ON bill_write_offs (bill_id);

ALTER TABLE bill_write_offs ENABLE ROW LEVEL SECURITY;
ALTER TABLE bill_write_offs FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON bill_write_offs
    USING (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on')
    WITH CHECK (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
                OR current_setting('app.rls_bypass', true) = 'on');

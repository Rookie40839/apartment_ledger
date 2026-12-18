-- L2: money a resident sent beyond their bills becomes credit for the flat instead of being refused.
-- 1. A submission may carry an extra amount on top of its bill parts (total_paise = parts + extra).
ALTER TABLE payment_submissions
    ADD COLUMN extra_paise BIGINT NOT NULL DEFAULT 0
        CONSTRAINT payment_submissions_extra_check CHECK (extra_paise >= 0);

-- 2. A part whose bill was paid or voided while it waited: the whole part became credit (CREDITED).
ALTER TABLE payments DROP CONSTRAINT payments_status_check;
ALTER TABLE payments ADD CONSTRAINT payments_status_check
    CHECK (status IN ('PENDING', 'SUBMITTED', 'CONFIRMED', 'FAILED', 'FLAGGED', 'CREDITED'));

-- 3. The credit's ledger pair points at its submission.
ALTER TABLE ledger_entries DROP CONSTRAINT le_reference_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_reference_type_check
    CHECK (reference_type IN ('BILL', 'BILL_VOID', 'PAYMENT', 'EXPENSE', 'JOURNAL', 'REVERSAL', 'LATE_FEE_WAIVER',
                              'ADVANCE', 'ADVANCE_APPLIED', 'REFUND', 'WRITE_OFF', 'WRITE_OFF_REVERSAL',
                              'PAYMENT_SUBMISSION'));

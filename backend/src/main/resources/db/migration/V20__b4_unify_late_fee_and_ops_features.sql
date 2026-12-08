-- =============================================
-- V20: B4 Unify LATE_FEE, add helpdesk_attachments
-- and notice_acknowledgements tables
-- =============================================

-- 1. Unify LATE_FEE_INCOME -> LATE_FEE and tighten le_account_type_check
UPDATE ledger_entries SET account_type = 'LATE_FEE' WHERE account_type = 'LATE_FEE_INCOME';

ALTER TABLE ledger_entries DROP CONSTRAINT le_account_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_account_type_check
    CHECK (account_type IN (
        'ACCOUNTS_RECEIVABLE',
        'MAINTENANCE_INCOME',
        'EXPENSE',
        'BANK',
        'LATE_FEE',
        'SPECIAL_CHARGE',
        'MANUAL'
    ));

-- 2. Helpdesk attachments table
CREATE TABLE helpdesk_attachments (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id    UUID            NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    s3_key          VARCHAR(500)    NOT NULL,
    file_name       VARCHAR(200)    NOT NULL,
    mime_type       VARCHAR(100)    NULL,
    size_bytes      INTEGER         NULL,
    uploaded_by     UUID            NOT NULL,
    uploaded_at     TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX helpdesk_attachments_complaint_idx ON helpdesk_attachments (complaint_id);

-- 3. Notice acknowledgements table
CREATE TABLE notice_acknowledgements (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    notice_id       UUID            NOT NULL REFERENCES notices(id) ON DELETE CASCADE,
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    user_id         UUID            NOT NULL,
    acknowledged_at TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT na_notice_user_key UNIQUE (notice_id, user_id)
);

CREATE INDEX na_notice_id_idx ON notice_acknowledgements (notice_id);

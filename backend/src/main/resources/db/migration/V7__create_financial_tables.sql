-- =============================================
-- V7: Financial tables
-- billing_config, flat_billing_config, bills, payments,
-- ledger_entries, journal_entries, expense_categories,
-- expenses, recurring_expense_templates, late_fee_waivers
-- =============================================

-- ---- Billing Config ----
CREATE TABLE billing_config (
    id                          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id                  UUID        NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    default_maintenance_paise   BIGINT      NOT NULL DEFAULT 0,
    due_day_of_month            INTEGER     NOT NULL DEFAULT 10,
    late_fee_type               VARCHAR(10) NOT NULL DEFAULT 'FLAT',
    late_fee_value_paise        BIGINT      NULL,
    late_fee_effective_from     DATE        NULL,
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT billing_config_society_key UNIQUE (society_id),
    CONSTRAINT billing_config_lf_type_check CHECK (late_fee_type IN ('FLAT', 'PERCENTAGE')),
    CONSTRAINT billing_config_due_day_check CHECK (due_day_of_month BETWEEN 1 AND 28)
);

-- ---- Flat Billing Config (per-flat overrides) ----
CREATE TABLE flat_billing_config (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id          UUID        NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_id             UUID        NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    custom_amount_paise BIGINT      NOT NULL,
    effective_from      DATE        NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX fbc_flat_id_idx ON flat_billing_config (flat_id);

-- ---- Bills ----
CREATE TABLE bills (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_id             UUID            NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    apt_code            VARCHAR(12)     NOT NULL,
    billing_month       DATE            NOT NULL,
    base_amount_paise   BIGINT          NOT NULL,
    late_fee_paise      BIGINT          NOT NULL DEFAULT 0,
    total_paise         BIGINT          NOT NULL,
    amount_paid_paise   BIGINT          NOT NULL DEFAULT 0,
    status              VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    due_date            DATE            NOT NULL,
    void_reason         TEXT            NULL,
    void_by             UUID            NULL REFERENCES admins(id),
    void_at             TIMESTAMPTZ     NULL,
    bill_type           VARCHAR(20)     NOT NULL DEFAULT 'MAINTENANCE',
    description         VARCHAR(300)    NULL,
    created_by          UUID            NOT NULL REFERENCES admins(id),
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT bills_status_check CHECK (status IN ('PENDING', 'PAID', 'PARTIALLY_PAID', 'OVERDUE', 'VOID')),
    CONSTRAINT bills_type_check CHECK (bill_type IN ('MAINTENANCE', 'SPECIAL_CHARGE')),
    CONSTRAINT bills_flat_billing_month_key UNIQUE (flat_id, billing_month, bill_type)
);

CREATE INDEX bills_society_id_idx ON bills (society_id);
CREATE INDEX bills_apt_code_idx ON bills (apt_code);
CREATE INDEX bills_status_idx ON bills (status);
CREATE INDEX bills_due_date_idx ON bills (due_date);

-- ---- Payments ----
CREATE TABLE payments (
    id                      UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id              UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    bill_id                 UUID            NOT NULL REFERENCES bills(id) ON DELETE CASCADE,
    flat_id                 UUID            NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    apt_code                VARCHAR(12)     NOT NULL,
    amount_paise            BIGINT          NOT NULL,
    payment_method          VARCHAR(20)     NOT NULL,
    payment_date            DATE            NOT NULL,
    reference_id            VARCHAR(200)    NULL,
    razorpay_order_id       VARCHAR(200)    NULL,
    razorpay_payment_id     VARCHAR(200)    NULL,
    status                  VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    receipt_s3_key          VARCHAR(500)    NULL,
    receipt_sent_at         TIMESTAMPTZ     NULL,
    recorded_by             UUID            NULL REFERENCES admins(id),
    notes                   TEXT            NULL,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT payments_method_check CHECK (payment_method IN ('ONLINE', 'CASH', 'CHEQUE', 'UPI', 'NEFT', 'BANK_TRANSFER')),
    CONSTRAINT payments_status_check CHECK (status IN ('PENDING', 'CONFIRMED', 'FAILED', 'FLAGGED'))
);

CREATE INDEX payments_bill_id_idx ON payments (bill_id);
CREATE INDEX payments_apt_code_idx ON payments (apt_code);
CREATE UNIQUE INDEX payments_razorpay_order_id_key ON payments (razorpay_order_id) WHERE razorpay_order_id IS NOT NULL;
CREATE UNIQUE INDEX payments_razorpay_payment_id_key ON payments (razorpay_payment_id) WHERE razorpay_payment_id IS NOT NULL;
CREATE INDEX payments_duplicate_check_idx ON payments (bill_id, amount_paise, created_at);

-- ---- Ledger Entries (IMMUTABLE) ----
CREATE TABLE ledger_entries (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_id             UUID            NULL REFERENCES flats(id),
    apt_code            VARCHAR(12)     NULL,
    account_type        VARCHAR(50)     NOT NULL,
    entry_type          VARCHAR(10)     NOT NULL,
    amount_paise        BIGINT          NOT NULL,
    description         VARCHAR(500)    NOT NULL,
    reference_type      VARCHAR(30)     NULL,
    reference_id        UUID            NULL,
    reversal_of_id      UUID            NULL REFERENCES ledger_entries(id),
    created_by          UUID            NULL REFERENCES admins(id),
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT le_account_type_check CHECK (account_type IN ('MAINTENANCE_INCOME', 'EXPENSE', 'BANK', 'LATE_FEE', 'SPECIAL_CHARGE', 'MANUAL')),
    CONSTRAINT le_entry_type_check CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT le_amount_positive CHECK (amount_paise > 0),
    CONSTRAINT le_reference_type_check CHECK (reference_type IN ('BILL', 'PAYMENT', 'EXPENSE', 'JOURNAL', 'REVERSAL'))
);

CREATE INDEX le_society_id_idx ON ledger_entries (society_id);
CREATE INDEX le_flat_id_idx ON ledger_entries (flat_id);
CREATE INDEX le_apt_code_idx ON ledger_entries (apt_code);
CREATE INDEX le_created_at_idx ON ledger_entries (created_at);
CREATE INDEX le_reference_idx ON ledger_entries (reference_type, reference_id);

-- Immutability: prevent UPDATE and DELETE on ledger_entries
CREATE OR REPLACE FUNCTION prevent_ledger_modification()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Ledger entries are immutable. Use reversal entries for corrections.';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER ledger_entries_no_update
    BEFORE UPDATE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION prevent_ledger_modification();

CREATE TRIGGER ledger_entries_no_delete
    BEFORE DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION prevent_ledger_modification();

-- ---- Journal Entries ----
CREATE TABLE journal_entries (
    id                      UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id              UUID        NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    entry_date              DATE        NOT NULL,
    description             TEXT        NOT NULL,
    debit_account           VARCHAR(50) NOT NULL,
    debit_amount_paise      BIGINT      NOT NULL,
    credit_account          VARCHAR(50) NOT NULL,
    credit_amount_paise     BIGINT      NOT NULL,
    created_by              UUID        NOT NULL REFERENCES admins(id),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX je_society_id_idx ON journal_entries (society_id);

-- ---- Expense Categories ----
CREATE TABLE expense_categories (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    name                VARCHAR(100)    NOT NULL,
    monthly_budget_paise BIGINT         NULL,
    is_default          BOOLEAN         NOT NULL DEFAULT FALSE
);

CREATE INDEX exp_cat_society_idx ON expense_categories (society_id);

-- ---- Expenses ----
CREATE TABLE expenses (
    id                          UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id                  UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    category_id                 UUID            NOT NULL REFERENCES expense_categories(id),
    expense_date                DATE            NOT NULL,
    amount_paise                BIGINT          NOT NULL,
    vendor                      VARCHAR(200)    NULL,
    description                 TEXT            NOT NULL,
    invoice_s3_key              VARCHAR(500)    NULL,
    is_recurring                BOOLEAN         NOT NULL DEFAULT FALSE,
    recurring_template_id       UUID            NULL,
    deleted                     BOOLEAN         NOT NULL DEFAULT FALSE,
    reversal_ledger_entry_id    UUID            NULL REFERENCES ledger_entries(id),
    created_by                  UUID            NOT NULL REFERENCES admins(id),
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX expenses_society_id_idx ON expenses (society_id);
CREATE INDEX expenses_category_date_idx ON expenses (category_id, expense_date);

-- ---- Recurring Expense Templates ----
CREATE TABLE recurring_expense_templates (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    category_id     UUID            NOT NULL REFERENCES expense_categories(id),
    amount_paise    BIGINT          NOT NULL,
    vendor          VARCHAR(200)    NULL,
    description     TEXT            NOT NULL,
    active          BOOLEAN         NOT NULL DEFAULT TRUE
);

-- ---- Late Fee Waivers ----
CREATE TABLE late_fee_waivers (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    bill_id             UUID            NOT NULL REFERENCES bills(id),
    apt_code            VARCHAR(12)     NOT NULL,
    waived_amount_paise BIGINT          NOT NULL,
    reason              TEXT            NOT NULL,
    waived_by           UUID            NOT NULL REFERENCES admins(id),
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX lfwaivers_bill_id_idx ON late_fee_waivers (bill_id);

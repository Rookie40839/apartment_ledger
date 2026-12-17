-- W5. 1. A voided maintenance bill no longer blocks billing that flat's month again.
DROP INDEX bills_flat_month_maintenance_key;
CREATE UNIQUE INDEX bills_flat_month_maintenance_key ON bills (flat_id, billing_month)
    WHERE bill_type = 'MAINTENANCE' AND status <> 'VOID';

-- 2. A bill made after its own due date gets no late fee before this day. NULL for every other bill.
ALTER TABLE bills ADD COLUMN late_fee_from DATE;

-- 3. A flat's own amount becomes a history, one row per month it changes. NULL amount: back to the
--    society's amount from that month. Existing rows stay as they are.
DROP INDEX fbc_flat_id_unique;
CREATE UNIQUE INDEX fbc_flat_month_unique ON flat_billing_config (flat_id, effective_from);
ALTER TABLE flat_billing_config ALTER COLUMN custom_amount_paise DROP NOT NULL;

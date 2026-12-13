-- =============================================
-- V27: Razorpay captures are de-duplicated by razorpay_payment_id only.
-- One order can be captured more than once (UPI retries), so neither the
-- payments table nor the advance ledger rows may be unique per order.
-- =============================================

-- Flyway runs as the table owner (al_owner), and FORCE ROW LEVEL SECURITY applies to
-- owners too: without this the backfill below would silently see no rows.
SET LOCAL app.rls_bypass = 'on';

-- 1. A second capture on one order that can still go to a part-paid bill needs
--    its own payments row. Keep payments_razorpay_payment_id_key.
DROP INDEX IF EXISTS payments_razorpay_order_id_key;

-- 2. Credit (advance) held from an online payment records which payment it came from.
ALTER TABLE ledger_entries ADD COLUMN razorpay_payment_id VARCHAR(200) NULL;

-- Existing online advances name their payment in the description
-- ("Online payment pay_XXXX ..."): copy it so redelivered webhooks stay idempotent.
UPDATE ledger_entries
   SET razorpay_payment_id = substring(description FROM 'Online payment (pay_[A-Za-z0-9]+)')
 WHERE reference_type = 'ADVANCE'
   AND description ~ 'Online payment pay_[A-Za-z0-9]+';

-- One advance pair (BANK debit + RESIDENT_ADVANCE credit) per captured payment.
CREATE UNIQUE INDEX ledger_entries_rzp_payment_account_key
    ON ledger_entries (razorpay_payment_id, account_type)
    WHERE razorpay_payment_id IS NOT NULL;

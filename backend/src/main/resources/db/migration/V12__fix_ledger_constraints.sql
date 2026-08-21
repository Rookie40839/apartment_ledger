-- =============================================
-- V12: Fix CHECK constraint mismatches between
-- Java code and DB constraints
-- =============================================

-- 1. Expand le_account_type_check to include account types used in Java code
ALTER TABLE ledger_entries DROP CONSTRAINT le_account_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_account_type_check
    CHECK (account_type IN (
        'MAINTENANCE_INCOME',
        'EXPENSE',
        'BANK',
        'LATE_FEE',
        'LATE_FEE_INCOME',
        'SPECIAL_CHARGE',
        'MANUAL'
    ));

-- 2. Expand le_reference_type_check to include reference types used in Java code
ALTER TABLE ledger_entries DROP CONSTRAINT le_reference_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_reference_type_check
    CHECK (reference_type IN (
        'BILL',
        'BILL_VOID',
        'PAYMENT',
        'EXPENSE',
        'JOURNAL',
        'REVERSAL',
        'LATE_FEE_WAIVER'
    ));

-- 3. Expand payments_method_check to include Razorpay online payments
ALTER TABLE payments DROP CONSTRAINT payments_method_check;
ALTER TABLE payments ADD CONSTRAINT payments_method_check
    CHECK (payment_method IN (
        'ONLINE',
        'CASH',
        'CHEQUE',
        'UPI',
        'NEFT',
        'BANK_TRANSFER'
    ));

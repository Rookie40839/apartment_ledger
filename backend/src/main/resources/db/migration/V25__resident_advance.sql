-- =============================================
-- V25: Resident advance (credit) account.
-- RESIDENT_ADVANCE is a liability: money the society holds for a flat
-- beyond what the flat currently owes.
-- =============================================

-- 1. le_account_type_check: list from V20 plus RESIDENT_ADVANCE
ALTER TABLE ledger_entries DROP CONSTRAINT le_account_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_account_type_check
    CHECK (account_type IN (
        'ACCOUNTS_RECEIVABLE',
        'MAINTENANCE_INCOME',
        'EXPENSE',
        'BANK',
        'LATE_FEE',
        'SPECIAL_CHARGE',
        'MANUAL',
        'RESIDENT_ADVANCE'
    ));

-- 2. le_reference_type_check: list from V12 plus ADVANCE, ADVANCE_APPLIED, REFUND
ALTER TABLE ledger_entries DROP CONSTRAINT le_reference_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_reference_type_check
    CHECK (reference_type IN (
        'BILL',
        'BILL_VOID',
        'PAYMENT',
        'EXPENSE',
        'JOURNAL',
        'REVERSAL',
        'LATE_FEE_WAIVER',
        'ADVANCE',
        'ADVANCE_APPLIED',
        'REFUND'
    ));

-- 3. payments_method_check: list from V12 plus ADVANCE (payment funded from credit)
ALTER TABLE payments DROP CONSTRAINT payments_method_check;
ALTER TABLE payments ADD CONSTRAINT payments_method_check
    CHECK (payment_method IN (
        'ONLINE',
        'CASH',
        'CHEQUE',
        'UPI',
        'NEFT',
        'BANK_TRANSFER',
        'ADVANCE'
    ));

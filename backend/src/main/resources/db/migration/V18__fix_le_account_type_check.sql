-- =============================================
-- V18: Recreate le_account_type_check to allow
-- all account_type values used in backend code
-- =============================================

ALTER TABLE ledger_entries DROP CONSTRAINT le_account_type_check;
ALTER TABLE ledger_entries ADD CONSTRAINT le_account_type_check
    CHECK (account_type IN (
        'ACCOUNTS_RECEIVABLE',
        'MAINTENANCE_INCOME',
        'EXPENSE',
        'BANK',
        'LATE_FEE',
        'LATE_FEE_INCOME',
        'SPECIAL_CHARGE',
        'MANUAL'
    ));

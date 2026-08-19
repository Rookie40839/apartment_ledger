-- =============================================
-- V11: Alter recurring_expense_templates and bills
-- =============================================

ALTER TABLE recurring_expense_templates
RENAME COLUMN vendor TO vendor_name;

ALTER TABLE recurring_expense_templates
RENAME COLUMN active TO is_active;

ALTER TABLE recurring_expense_templates
ADD COLUMN title VARCHAR(100),
ADD COLUMN cron_expression VARCHAR(50),
ADD COLUMN next_run_at TIMESTAMPTZ,
ADD COLUMN created_at TIMESTAMPTZ DEFAULT NOW(),
ADD COLUMN updated_at TIMESTAMPTZ DEFAULT NOW();

-- update existing records just in case
UPDATE recurring_expense_templates SET title = 'Default Title', cron_expression = '0 0 1 * * ?' WHERE title IS NULL;

ALTER TABLE recurring_expense_templates
ALTER COLUMN title SET NOT NULL,
ALTER COLUMN cron_expression SET NOT NULL;

-- Bills late_fee_waive_reason
ALTER TABLE bills
ADD COLUMN late_fee_waive_reason VARCHAR(300);

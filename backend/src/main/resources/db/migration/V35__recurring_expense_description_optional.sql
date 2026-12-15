-- The API, the entity and both apps treat a recurring expense's description as optional, but the
-- V7 column was NOT NULL, so adding one without a description (always, on Android) failed with 409.
ALTER TABLE recurring_expense_templates
    ALTER COLUMN description DROP NOT NULL;

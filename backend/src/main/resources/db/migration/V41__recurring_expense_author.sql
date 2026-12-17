-- W3: expenses and ledger rows need a real admin as their author. The job used a made-up id, so no
-- recurring expense could be saved. Each template now keeps the admin who set it up.

-- FORCE ROW LEVEL SECURITY applies to the table owner too: without this the UPDATE sees no rows.
SET LOCAL app.rls_bypass = 'on';

ALTER TABLE recurring_expense_templates
    ADD COLUMN created_by     UUID NULL REFERENCES admins(id),
    ADD COLUMN failed_nights  INT  NOT NULL DEFAULT 0,
    ADD COLUMN last_failed_on DATE NULL;

UPDATE recurring_expense_templates t
   SET created_by = (SELECT a.id FROM admins a
                      WHERE a.society_id = t.society_id AND a.role = 'SUPER_ADMIN'
                      ORDER BY a.created_at, a.id LIMIT 1);

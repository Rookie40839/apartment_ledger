-- HD-002: a complaint needs a category, but no society ever got one, so residents could not raise
-- complaints. New societies get these five when they register (RegistrationService); this gives them
-- to the existing ones. A society that already has a category of its own is left alone.

-- FORCE ROW LEVEL SECURITY applies to the table owner too: without this the INSERT is refused.
SET LOCAL app.rls_bypass = 'on';

INSERT INTO complaint_categories (society_id, name, is_default)
SELECT s.id, c.name, TRUE
  FROM societies s
 CROSS JOIN (VALUES ('Lift'), ('Water'), ('Electricity'), ('Common Area'), ('Other')) AS c(name)
 WHERE NOT EXISTS (SELECT 1 FROM complaint_categories d WHERE d.society_id = s.id);

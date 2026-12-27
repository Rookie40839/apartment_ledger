-- Every document needs a category, but no society ever got one, so no document could be uploaded.
-- New societies get these four when they register (RegistrationService); this gives them to the existing ones.

-- FORCE ROW LEVEL SECURITY applies to the table owner too: without this the INSERT is refused.
SET LOCAL app.rls_bypass = 'on';

INSERT INTO document_categories (society_id, name, is_default)
SELECT s.id, c.name, TRUE
  FROM societies s
 CROSS JOIN (VALUES ('Policy'), ('Financial'), ('Meeting Minutes'), ('Other')) AS c(name)
 WHERE NOT EXISTS (SELECT 1 FROM document_categories d WHERE d.society_id = s.id);

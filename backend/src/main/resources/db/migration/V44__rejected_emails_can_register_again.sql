-- W6: a rejected registration no longer holds its email. The person registers again as a new row and
-- the rejected row stays as the record. Every other status still means one email = one account.
ALTER TABLE admins DROP CONSTRAINT admins_email_key;
DROP INDEX admins_lower_email_key;
CREATE UNIQUE INDEX admins_lower_email_key ON admins (lower(email)) WHERE status <> 'REJECTED';

DROP INDEX residents_society_email_key;
DROP INDEX residents_lower_email_key;
CREATE UNIQUE INDEX residents_lower_email_key ON residents (lower(email)) WHERE status <> 'REJECTED';

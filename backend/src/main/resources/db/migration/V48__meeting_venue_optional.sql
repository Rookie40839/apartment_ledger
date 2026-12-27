-- The website and the app offer the venue as optional and show meetings without one.
ALTER TABLE meetings ALTER COLUMN venue DROP NOT NULL;

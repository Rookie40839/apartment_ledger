-- FT3
-- DP-005: an admin can remove a poll (kept for the record, hidden from everyone).
ALTER TABLE polls ADD COLUMN is_removed BOOLEAN NOT NULL DEFAULT FALSE;
-- HD-002: complaint categories are deactivated, never deleted while complaints use them.
ALTER TABLE complaint_categories ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE;

-- Reported replies: an admin can remove one reply without removing the whole discussion.
-- Soft, like discussions: the row stays for the record and is hidden from every list.
ALTER TABLE discussion_replies ADD COLUMN is_removed BOOLEAN NOT NULL DEFAULT FALSE;

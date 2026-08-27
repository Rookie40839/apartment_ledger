-- =============================================
-- V14: Change CHAR to VARCHAR in societies
-- Fixes Hibernate schema validation error for bpchar
-- =============================================

ALTER TABLE societies ALTER COLUMN address_pin TYPE VARCHAR(6);
ALTER TABLE societies ALTER COLUMN apt_code_prefix TYPE VARCHAR(3);

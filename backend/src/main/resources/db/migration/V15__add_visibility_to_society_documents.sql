-- =============================================
-- V15: Add visibility column to society_documents
-- Fixes Hibernate schema validation error
-- =============================================

ALTER TABLE society_documents ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'ALL';

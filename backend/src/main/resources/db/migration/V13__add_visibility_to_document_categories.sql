-- =============================================
-- V13: Add visibility column to document_categories
-- Fixes Hibernate schema validation error
-- =============================================

ALTER TABLE document_categories ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'ALL';

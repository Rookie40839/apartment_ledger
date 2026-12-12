-- =============================================
-- V26: at most one custom maintenance amount per flat.
-- Bill generation reads it with a single-row lookup; a second row would
-- make generation fail for the whole society. Nothing wrote this table
-- before the per-flat billing endpoint, so no duplicates can exist.
-- =============================================
CREATE UNIQUE INDEX fbc_flat_id_unique ON flat_billing_config (flat_id);
DROP INDEX IF EXISTS fbc_flat_id_idx;

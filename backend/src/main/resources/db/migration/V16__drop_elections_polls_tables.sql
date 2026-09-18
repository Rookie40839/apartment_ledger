-- ==============================================================================
-- V16: Drop Elections and Polls Tables
-- Per Backend Technical Spec v1.0 (BS-09) and UI Spec v2.0
-- "Elections, polls, and notice acknowledgements removed from all modules."
-- ==============================================================================

DROP TABLE IF EXISTS election_votes CASCADE;
DROP TABLE IF EXISTS nominations CASCADE;
DROP TABLE IF EXISTS election_positions CASCADE;
DROP TABLE IF EXISTS elections CASCADE;

DROP TABLE IF EXISTS poll_votes CASCADE;
DROP TABLE IF EXISTS poll_options CASCADE;
DROP TABLE IF EXISTS polls CASCADE;

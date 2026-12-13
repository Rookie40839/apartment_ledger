-- FX7 (HD-003): ticket ids are TKT-<IST year>-<per-society sequence>, so two societies
-- both have a TKT-2026-0001. Unique within a society instead of across all of them.
-- Existing random ids (TKT-XXXXXXXX) are unique already and keep their values.
ALTER TABLE complaints DROP CONSTRAINT complaints_ticket_id_key;
ALTER TABLE complaints ADD CONSTRAINT complaints_society_ticket_id_key UNIQUE (society_id, ticket_id);

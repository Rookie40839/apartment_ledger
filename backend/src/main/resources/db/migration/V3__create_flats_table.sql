-- =============================================
-- V3: flats table
-- Physical apartment units within a society
-- =============================================

CREATE TABLE flats (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_number     VARCHAR(20)     NOT NULL,
    block           VARCHAR(10)     NULL,
    floor           INTEGER         NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'VACANT',
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT flats_society_flat_key UNIQUE (society_id, flat_number),
    CONSTRAINT flats_status_check CHECK (status IN ('OCCUPIED', 'VACANT', 'PARTIAL'))
);

CREATE INDEX flats_society_id_idx ON flats (society_id);

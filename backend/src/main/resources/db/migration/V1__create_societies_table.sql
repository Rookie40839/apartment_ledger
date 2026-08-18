-- =============================================
-- V1: societies table
-- The foundational table. Every other table references society_id.
-- =============================================

CREATE TABLE societies (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(200)    NOT NULL,
    apt_code_prefix CHAR(3)         NOT NULL,
    last_apt_code_seq BIGINT        NOT NULL DEFAULT 0,
    last_ticket_seq   INTEGER       NOT NULL DEFAULT 0,
    address_street  VARCHAR(300)    NOT NULL,
    address_city    VARCHAR(100)    NOT NULL,
    address_state   VARCHAR(100)    NOT NULL,
    address_pin     CHAR(6)         NOT NULL,
    lat             DECIMAL(10,7)   NOT NULL,
    lng             DECIMAL(10,7)   NOT NULL,
    location_accuracy_m INTEGER     NULL,
    flat_count_approx  INTEGER      NOT NULL DEFAULT 0,
    status          VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT societies_apt_code_prefix_key UNIQUE (apt_code_prefix),
    CONSTRAINT societies_status_check CHECK (status IN ('ACTIVE', 'SUSPENDED', 'TRIAL'))
);

CREATE INDEX societies_pin_name_idx ON societies (address_pin, name);

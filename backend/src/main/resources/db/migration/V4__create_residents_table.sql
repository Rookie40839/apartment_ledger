-- =============================================
-- V4: residents table
-- Resident users with apartment codes and GPS registration data
-- =============================================

CREATE TABLE residents (
    id                      UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id              UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_id                 UUID            NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    apt_code                VARCHAR(12)     NOT NULL,
    full_name               VARCHAR(200)    NOT NULL,
    email                   VARCHAR(300)    NOT NULL,
    mobile                  VARCHAR(15)     NOT NULL,
    password_hash           VARCHAR(255)    NOT NULL,
    ownership_type          VARCHAR(20)     NOT NULL,
    move_in_date            DATE            NOT NULL,
    status                  VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    reg_lat                 DECIMAL(10,7)   NULL,
    reg_lng                 DECIMAL(10,7)   NULL,
    reg_location_accuracy_m INTEGER         NULL,
    reg_location_match      VARCHAR(10)     NULL,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT residents_apt_code_key UNIQUE (apt_code),
    CONSTRAINT residents_ownership_check CHECK (ownership_type IN ('OWNER', 'TENANT', 'FAMILY')),
    CONSTRAINT residents_status_check CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT residents_location_match_check CHECK (reg_location_match IN ('GREEN', 'YELLOW', 'RED'))
);

CREATE INDEX residents_society_id_idx ON residents (society_id);
CREATE INDEX residents_flat_id_idx ON residents (flat_id);
CREATE UNIQUE INDEX residents_society_email_key ON residents (society_id, email);

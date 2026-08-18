-- =============================================
-- V2: admins table
-- Admin users: SUPER_ADMIN, ADMIN, ACCOUNTANT, AUDITOR
-- =============================================

CREATE TABLE admins (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    full_name       VARCHAR(200)    NOT NULL,
    email           VARCHAR(300)    NOT NULL,
    mobile          VARCHAR(15)     NOT NULL,
    password_hash   VARCHAR(255)    NOT NULL,
    role            VARCHAR(30)     NOT NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT admins_email_key UNIQUE (email),
    CONSTRAINT admins_role_check CHECK (role IN ('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')),
    CONSTRAINT admins_status_check CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX admins_society_id_idx ON admins (society_id);

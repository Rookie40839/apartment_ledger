-- =============================================
-- V5: invite_tokens table
-- Admin-generated invite links for residents and additional admins
-- =============================================

CREATE TABLE invite_tokens (
    id                      UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id              UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_id                 UUID            NULL REFERENCES flats(id) ON DELETE SET NULL,
    target_role             VARCHAR(30)     NOT NULL,
    pre_assigned_apt_code   VARCHAR(12)     NULL,
    email                   VARCHAR(300)    NOT NULL,
    token_hash              VARCHAR(255)    NOT NULL,
    expires_at              TIMESTAMPTZ     NOT NULL,
    used                    BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT invite_tokens_token_hash_key UNIQUE (token_hash),
    CONSTRAINT invite_tokens_role_check CHECK (target_role IN ('RESIDENT', 'ADMIN', 'ACCOUNTANT', 'AUDITOR'))
);

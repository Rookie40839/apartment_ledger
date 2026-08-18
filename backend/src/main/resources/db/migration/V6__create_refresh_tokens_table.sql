-- =============================================
-- V6: refresh_tokens table
-- JWT refresh token storage for session management
-- =============================================

CREATE TABLE refresh_tokens (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID            NOT NULL,
    user_type       VARCHAR(10)     NOT NULL,
    token_hash      VARCHAR(255)    NOT NULL,
    expires_at      TIMESTAMPTZ     NOT NULL,
    revoked         BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT refresh_tokens_token_hash_key UNIQUE (token_hash),
    CONSTRAINT refresh_tokens_user_type_check CHECK (user_type IN ('RESIDENT', 'ADMIN'))
);

CREATE INDEX refresh_tokens_user_id_idx ON refresh_tokens (user_id);

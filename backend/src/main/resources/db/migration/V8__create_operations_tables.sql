-- =============================================
-- V8: Operations tables
-- Complaints, Documents, Community, Notifications,
-- Audit Log, Ad Slots, Sheets Config
-- =============================================

-- ---- Complaint Categories ----
CREATE TABLE complaint_categories (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    name            VARCHAR(100)    NOT NULL,
    is_default      BOOLEAN         NOT NULL DEFAULT FALSE
);

-- ---- Complaints ----
CREATE TABLE complaints (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    ticket_id           VARCHAR(20)     NOT NULL,
    resident_id         UUID            NOT NULL REFERENCES residents(id),
    apt_code            VARCHAR(12)     NOT NULL,
    flat_id             UUID            NOT NULL REFERENCES flats(id),
    category_id         UUID            NOT NULL REFERENCES complaint_categories(id),
    title               VARCHAR(100)    NOT NULL,
    description         TEXT            NOT NULL,
    status              VARCHAR(20)     NOT NULL DEFAULT 'OPEN',
    assigned_to         UUID            NULL REFERENCES admins(id),
    resolution_notes    TEXT            NULL,
    resolved_at         TIMESTAMPTZ     NULL,
    closed_at           TIMESTAMPTZ     NULL,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT complaints_ticket_id_key UNIQUE (ticket_id),
    CONSTRAINT complaints_status_check CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'))
);

CREATE INDEX complaints_society_id_idx ON complaints (society_id);
CREATE INDEX complaints_apt_code_idx ON complaints (apt_code);
CREATE INDEX complaints_status_idx ON complaints (status);

-- ---- Complaint Attachments ----
CREATE TABLE complaint_attachments (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id    UUID            NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
    s3_key          VARCHAR(500)    NOT NULL,
    file_name       VARCHAR(200)    NOT NULL,
    mime_type       VARCHAR(100)    NOT NULL,
    size_bytes      INTEGER         NOT NULL,
    uploaded_at     TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

-- ---- Complaint Timeline ----
CREATE TABLE complaint_timeline (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id    UUID            NOT NULL REFERENCES complaints(id) ON DELETE CASCADE,
    actor_id        UUID            NOT NULL,
    actor_type      VARCHAR(10)     NOT NULL,
    action          VARCHAR(30)     NOT NULL,
    old_status      VARCHAR(20)     NULL,
    new_status      VARCHAR(20)     NULL,
    note            TEXT            NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT ct_actor_type_check CHECK (actor_type IN ('RESIDENT', 'ADMIN')),
    CONSTRAINT ct_action_check CHECK (action IN ('STATUS_CHANGE', 'COMMENT', 'ASSIGNMENT'))
);

CREATE INDEX ct_complaint_id_idx ON complaint_timeline (complaint_id);

-- ---- Document Categories ----
CREATE TABLE document_categories (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    name            VARCHAR(100)    NOT NULL,
    is_default      BOOLEAN         NOT NULL DEFAULT FALSE
);

-- ---- Society Documents ----
CREATE TABLE society_documents (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    category_id     UUID            NOT NULL REFERENCES document_categories(id),
    title           VARCHAR(200)    NOT NULL,
    description     TEXT            NULL,
    s3_key          VARCHAR(500)    NOT NULL,
    file_name       VARCHAR(200)    NOT NULL,
    mime_type       VARCHAR(100)    NOT NULL,
    size_bytes      INTEGER         NOT NULL,
    is_pinned       BOOLEAN         NOT NULL DEFAULT FALSE,
    is_archived     BOOLEAN         NOT NULL DEFAULT FALSE,
    uploaded_by     UUID            NOT NULL REFERENCES admins(id),
    uploaded_at     TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX docs_society_id_idx ON society_documents (society_id);
CREATE INDEX docs_search_idx ON society_documents (society_id, is_archived, is_pinned);

-- ---- Notices ----
CREATE TABLE notices (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    title               VARCHAR(200)    NOT NULL,
    body                TEXT            NOT NULL,
    attachment_s3_key   VARCHAR(500)    NULL,
    expiry_date         DATE            NULL,
    is_urgent           BOOLEAN         NOT NULL DEFAULT FALSE,
    is_archived         BOOLEAN         NOT NULL DEFAULT FALSE,
    posted_by           UUID            NOT NULL REFERENCES admins(id),
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX notices_society_id_idx ON notices (society_id);
CREATE INDEX notices_expiry_archived_idx ON notices (expiry_date, is_archived);

-- ---- Meetings ----
CREATE TABLE meetings (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    title           VARCHAR(200)    NOT NULL,
    scheduled_at    TIMESTAMPTZ     NOT NULL,
    venue           VARCHAR(300)    NOT NULL,
    agenda          TEXT            NULL,
    minutes_s3_key  VARCHAR(500)    NULL,
    scheduled_by    UUID            NOT NULL REFERENCES admins(id),
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX meetings_society_scheduled_idx ON meetings (society_id, scheduled_at);

-- ---- Meeting RSVPs ----
CREATE TABLE meeting_rsvps (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    meeting_id      UUID            NOT NULL REFERENCES meetings(id) ON DELETE CASCADE,
    resident_id     UUID            NOT NULL REFERENCES residents(id) ON DELETE CASCADE,
    response        VARCHAR(15)     NOT NULL,
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT rsvp_meeting_resident_key UNIQUE (meeting_id, resident_id),
    CONSTRAINT rsvp_response_check CHECK (response IN ('ATTENDING', 'NOT_ATTENDING', 'MAYBE'))
);

-- ---- Discussions ----
CREATE TABLE discussions (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    title           VARCHAR(200)    NOT NULL,
    body            TEXT            NOT NULL,
    author_id       UUID            NOT NULL,
    author_type     VARCHAR(10)     NOT NULL,
    is_pinned       BOOLEAN         NOT NULL DEFAULT FALSE,
    is_closed       BOOLEAN         NOT NULL DEFAULT FALSE,
    is_removed      BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT disc_author_type_check CHECK (author_type IN ('RESIDENT', 'ADMIN'))
);

CREATE INDEX discussions_society_id_idx ON discussions (society_id);

-- ---- Discussion Replies ----
CREATE TABLE discussion_replies (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    discussion_id   UUID            NOT NULL REFERENCES discussions(id) ON DELETE CASCADE,
    author_id       UUID            NOT NULL,
    author_type     VARCHAR(10)     NOT NULL,
    body            TEXT            NOT NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT dr_author_type_check CHECK (author_type IN ('RESIDENT', 'ADMIN'))
);

CREATE INDEX replies_discussion_id_idx ON discussion_replies (discussion_id);

-- ---- Notifications ----
CREATE TABLE notifications (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    user_id         UUID            NOT NULL,
    user_type       VARCHAR(10)     NOT NULL,
    type            VARCHAR(50)     NOT NULL,
    title           VARCHAR(200)    NOT NULL,
    body            TEXT            NOT NULL,
    link            VARCHAR(500)    NULL,
    is_read         BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    archived_at     TIMESTAMPTZ     NULL,

    CONSTRAINT notif_user_type_check CHECK (user_type IN ('RESIDENT', 'ADMIN'))
);

CREATE INDEX notif_user_unread_idx ON notifications (user_id, is_read, created_at);
CREATE INDEX notif_society_id_idx ON notifications (society_id);

-- ---- Audit Log (IMMUTABLE) ----
CREATE TABLE audit_log (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id      UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    actor_id        UUID            NOT NULL,
    actor_type      VARCHAR(10)     NOT NULL,
    actor_role      VARCHAR(30)     NULL,
    module          VARCHAR(30)     NOT NULL,
    action          VARCHAR(50)     NOT NULL,
    record_type     VARCHAR(50)     NULL,
    record_id       UUID            NULL,
    apt_code        VARCHAR(12)     NULL,
    old_value       JSONB           NULL,
    new_value       JSONB           NULL,
    is_enhanced     BOOLEAN         NOT NULL DEFAULT FALSE,
    ip_address      VARCHAR(50)     NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT audit_actor_type_check CHECK (actor_type IN ('RESIDENT', 'ADMIN', 'SYSTEM'))
);

CREATE INDEX audit_society_id_idx ON audit_log (society_id);
CREATE INDEX audit_actor_idx ON audit_log (actor_id);
CREATE INDEX audit_module_action_idx ON audit_log (module, action);
CREATE INDEX audit_apt_code_idx ON audit_log (apt_code);
CREATE INDEX audit_created_at_idx ON audit_log (created_at);

-- Immutability trigger for audit_log
CREATE TRIGGER audit_log_no_update
    BEFORE UPDATE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION prevent_ledger_modification();

CREATE TRIGGER audit_log_no_delete
    BEFORE DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION prevent_ledger_modification();

-- ---- Ad Slots ----
CREATE TABLE ad_slots (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    slot_key        VARCHAR(50)     NOT NULL,
    provider        VARCHAR(50)     NOT NULL,
    ad_unit_id      VARCHAR(200)    NOT NULL,
    is_active       BOOLEAN         NOT NULL DEFAULT TRUE,
    excluded_roles  VARCHAR(200)    NULL,

    CONSTRAINT ad_slots_slot_key_key UNIQUE (slot_key)
);

-- Seed default ad slots
INSERT INTO ad_slots (slot_key, provider, ad_unit_id, is_active, excluded_roles) VALUES
    ('GLOBAL_TOP', 'PLACEHOLDER', 'dev-top-slot', TRUE, 'AUDITOR'),
    ('GLOBAL_BOTTOM', 'PLACEHOLDER', 'dev-bottom-slot', TRUE, 'AUDITOR');

-- ---- Sheets Config ----
CREATE TABLE sheets_config (
    id                                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id                          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    enabled                             BOOLEAN         NOT NULL DEFAULT FALSE,
    sheet_id                            VARCHAR(200)    NULL,
    service_account_credentials_s3_key  VARCHAR(500)    NULL,
    last_sync_at                        TIMESTAMPTZ     NULL,
    last_sync_status                    VARCHAR(20)     NULL,

    CONSTRAINT sheets_config_society_key UNIQUE (society_id),
    CONSTRAINT sheets_sync_status_check CHECK (last_sync_status IN ('SUCCESS', 'FAILED'))
);

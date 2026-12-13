-- FT5: registrations that fail the location check wait for approval.

-- Residents and admins: approved by their society's ADMIN/SUPER_ADMIN.
ALTER TABLE residents DROP CONSTRAINT residents_status_check;
ALTER TABLE residents ADD CONSTRAINT residents_status_check
    CHECK (status IN ('ACTIVE', 'INACTIVE', 'PENDING_APPROVAL', 'REJECTED'));
ALTER TABLE residents
    ADD COLUMN rejection_reason VARCHAR(500) NULL,
    ADD COLUMN decided_by       UUID         NULL,
    ADD COLUMN decided_at       TIMESTAMPTZ  NULL;

ALTER TABLE admins DROP CONSTRAINT admins_status_check;
ALTER TABLE admins ADD CONSTRAINT admins_status_check
    CHECK (status IN ('ACTIVE', 'INACTIVE', 'PENDING_APPROVAL', 'REJECTED'));
ALTER TABLE admins
    ADD COLUMN rejection_reason          VARCHAR(500)  NULL,
    ADD COLUMN decided_by                UUID          NULL,
    ADD COLUMN decided_at                TIMESTAMPTZ   NULL,
    -- Where an invited admin registered from (residents already have reg_lat/reg_lng).
    ADD COLUMN reg_lat                   DECIMAL(10,7) NULL,
    ADD COLUMN reg_lng                   DECIMAL(10,7) NULL,
    ADD COLUMN reg_location_accuracy_m   INTEGER       NULL,
    -- Platform admins approve new societies. Set at startup from PLATFORM_ADMIN_EMAILS.
    ADD COLUMN is_platform_admin         BOOLEAN       NOT NULL DEFAULT FALSE;

-- Societies: approved by a platform admin. societies is not under row-level security.
ALTER TABLE societies DROP CONSTRAINT societies_status_check;
ALTER TABLE societies ADD CONSTRAINT societies_status_check
    CHECK (status IN ('ACTIVE', 'SUSPENDED', 'TRIAL', 'PENDING_APPROVAL', 'REJECTED'));
ALTER TABLE societies
    ADD COLUMN rejection_reason VARCHAR(500) NULL,
    ADD COLUMN decided_by       UUID         NULL,
    ADD COLUMN decided_at       TIMESTAMPTZ  NULL;

CREATE INDEX residents_pending_idx ON residents (society_id) WHERE status = 'PENDING_APPROVAL';
CREATE INDEX admins_pending_idx ON admins (society_id) WHERE status = 'PENDING_APPROVAL';
CREATE INDEX societies_pending_idx ON societies (created_at) WHERE status = 'PENDING_APPROVAL';

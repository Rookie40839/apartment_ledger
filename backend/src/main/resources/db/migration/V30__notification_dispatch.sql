-- FT1: one row per reminder that went out, so each is sent once only. The jobs insert the
-- row first (ON CONFLICT DO NOTHING) and send only if the insert added it.
-- kind: BILL_DUE_3D, BILL_OVERDUE_1D, BILL_OVERDUE_7D, BILL_OVERDUE_15D, MEETING_24H, ADMIN_DIGEST.
-- reference_id: the bill, the meeting, or the society (digest). recipient_id: resident or admin.
CREATE TABLE notification_dispatch (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    society_id    UUID         NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    kind          VARCHAR(40)  NOT NULL,
    reference_id  UUID         NOT NULL,
    recipient_id  UUID         NOT NULL,
    sent_on       DATE         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT notification_dispatch_once UNIQUE (society_id, kind, reference_id, recipient_id, sent_on)
);

-- Same tenant isolation as every other society table (see V23).
ALTER TABLE notification_dispatch ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_dispatch FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_policy ON notification_dispatch
    USING (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on')
    WITH CHECK (society_id = NULLIF(current_setting('app.current_society_id', true), '')::uuid
           OR current_setting('app.rls_bypass', true) = 'on');

ALTER TABLE beneficiary_notifications ALTER COLUMN application_id DROP NOT NULL;
ALTER TABLE beneficiary_notifications ALTER COLUMN beneficiary_id DROP NOT NULL;
ALTER TABLE beneficiary_notifications ALTER COLUMN recipient_phone DROP NOT NULL;
ALTER TABLE beneficiary_notifications ADD COLUMN IF NOT EXISTS recipient_account_id UUID;
ALTER TABLE beneficiary_notifications ADD COLUMN IF NOT EXISTS resource_type VARCHAR(255);
ALTER TABLE beneficiary_notifications ADD COLUMN IF NOT EXISTS resource_id UUID;
ALTER TABLE beneficiary_notifications ADD COLUMN IF NOT EXISTS event_key VARCHAR(160);
CREATE UNIQUE INDEX IF NOT EXISTS idx_notice_event_key ON beneficiary_notifications(event_key);
CREATE INDEX IF NOT EXISTS idx_beneficiary_inbox ON beneficiary_notifications(beneficiary_id, created_at);
CREATE INDEX IF NOT EXISTS idx_beneficiary_unread ON beneficiary_notifications(beneficiary_id, read_at);
CREATE INDEX IF NOT EXISTS idx_account_inbox ON beneficiary_notifications(recipient_account_id, created_at);
CREATE INDEX IF NOT EXISTS idx_account_unread ON beneficiary_notifications(recipient_account_id, read_at);
ALTER TABLE officer_notifications ADD COLUMN IF NOT EXISTS read_at TIMESTAMP;
CREATE INDEX IF NOT EXISTS idx_officer_inbox_owner ON officer_notifications(lower(officer_id), created_at);
CREATE INDEX IF NOT EXISTS idx_officer_inbox_unread ON officer_notifications(lower(officer_id), read);

ALTER TABLE verification_tasks ADD COLUMN IF NOT EXISTS escalated_at TIMESTAMP;
ALTER TABLE verification_tasks ADD COLUMN IF NOT EXISTS escalation_acknowledged_at TIMESTAMP;
ALTER TABLE verification_tasks ADD COLUMN IF NOT EXISTS escalation_original_assignee VARCHAR(255);
ALTER TABLE verification_tasks ADD COLUMN IF NOT EXISTS escalated_to VARCHAR(255);
CREATE INDEX IF NOT EXISTS idx_tasks_escalation_due ON verification_tasks(status, due_at);
CREATE INDEX IF NOT EXISTS idx_tasks_escalation_followup ON verification_tasks(status, escalation_level, escalated_at);

CREATE INDEX IF NOT EXISTS idx_audit_occurred ON operational_audit_events(occurred_at);
CREATE INDEX IF NOT EXISTS idx_audit_actor ON operational_audit_events(actor_id, occurred_at);
CREATE INDEX IF NOT EXISTS idx_audit_action ON operational_audit_events(action, occurred_at);

ALTER TABLE officer_notifications ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON officer_notifications FROM PUBLIC;
DO $private_officer_notices$
DECLARE
    api_role text;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon','authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=api_role) THEN
            EXECUTE format('REVOKE ALL ON officer_notifications FROM %I',api_role);
        END IF;
    END LOOP;
END $private_officer_notices$;
CREATE INDEX IF NOT EXISTS idx_officer_notice_task_event ON officer_notifications(task_id, event_type, lower(officer_id));

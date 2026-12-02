ALTER TABLE scheme_compliance_requirements ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE non_compliance_flags
    ADD COLUMN IF NOT EXISTS beneficiary_id UUID REFERENCES beneficiaries(id),
    ADD COLUMN IF NOT EXISTS due_date DATE,
    ADD COLUMN IF NOT EXISTS days_overdue BIGINT,
    ADD COLUMN IF NOT EXISTS resolution_details TEXT,
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

UPDATE non_compliance_flags f
SET due_date = r.due_date,
    beneficiary_id = r.beneficiary_id,
    days_overdue = GREATEST(1, COALESCE(f.resolved_at::date, CURRENT_DATE) - r.due_date)
FROM compliance_requirements r
WHERE f.requirement_id = r.id AND f.due_date IS NULL;

CREATE TABLE IF NOT EXISTS compliance_reminder_settings (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    enabled BOOLEAN NOT NULL DEFAULT TRUE
);
ALTER TABLE compliance_reminder_settings ENABLE ROW LEVEL SECURITY;
DO $$ BEGIN
    IF to_regclass('public.fund_utilizations') IS NOT NULL THEN
        CREATE INDEX IF NOT EXISTS idx_utilization_review_queue ON fund_utilizations (application_id, verification_status, created_at DESC);
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_compliance_review_queue ON compliance_requirements (application_id, status, due_date);

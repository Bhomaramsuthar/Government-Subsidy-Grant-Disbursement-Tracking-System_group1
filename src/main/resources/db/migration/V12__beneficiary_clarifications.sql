CREATE TABLE IF NOT EXISTS beneficiary_clarifications (
    id UUID PRIMARY KEY,
    application_id UUID NOT NULL REFERENCES grant_application(id),
    requesting_task_id UUID NOT NULL UNIQUE REFERENCES verification_tasks(id),
    followup_task_id UUID NOT NULL REFERENCES verification_tasks(id),
    action VARCHAR(60) NOT NULL,
    instructions VARCHAR(2000) NOT NULL,
    requested_at TIMESTAMP NOT NULL,
    due_at TIMESTAMP,
    response VARCHAR(4000),
    evidence_document_id UUID REFERENCES application_documents(id),
    responded_at TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_beneficiary_clarifications_application
    ON beneficiary_clarifications(application_id, requested_at DESC);
ALTER TABLE beneficiary_clarifications ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON beneficiary_clarifications FROM PUBLIC;
DO $$
DECLARE api_role TEXT;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = api_role) THEN
            EXECUTE format('REVOKE ALL ON beneficiary_clarifications FROM %I', api_role);
        END IF;
    END LOOP;
END $$;

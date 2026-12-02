CREATE TABLE IF NOT EXISTS beneficiary_support_tickets (
    id UUID PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    beneficiary_id UUID NOT NULL REFERENCES beneficiaries(id),
    application_id UUID REFERENCES grant_application(id),
    evidence_document_id UUID REFERENCES application_documents(id),
    subject VARCHAR(160) NOT NULL,
    description VARCHAR(4000) NOT NULL,
    reply VARCHAR(4000),
    opened_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_support_beneficiary ON beneficiary_support_tickets(beneficiary_id, opened_at DESC);
CREATE INDEX IF NOT EXISTS idx_support_open ON beneficiary_support_tickets(opened_at DESC) WHERE resolved_at IS NULL;
ALTER TABLE beneficiary_support_tickets ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON beneficiary_support_tickets FROM PUBLIC;
DO $$
DECLARE api_role TEXT;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = api_role) THEN
            EXECUTE format('REVOKE ALL ON beneficiary_support_tickets FROM %I', api_role);
        END IF;
    END LOOP;
END $$;

CREATE TABLE IF NOT EXISTS fund_utilizations (
    id UUID PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    application_id UUID NOT NULL REFERENCES grant_application(id),
    disbursement_stage_id UUID REFERENCES disbursement_stages(id),
    amount_disbursed NUMERIC(19, 2) NOT NULL,
    amount_utilized NUMERIC(19, 2) NOT NULL,
    utilization_date DATE NOT NULL,
    category VARCHAR(255),
    description TEXT,
    verification_status VARCHAR(255) NOT NULL,
    recorded_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT ck_utilization_amount CHECK (amount_utilized >= 0 AND amount_utilized <= amount_disbursed)
);

ALTER TABLE fund_utilizations
    ADD COLUMN IF NOT EXISTS evidence_document_id UUID REFERENCES application_documents(id),
    ADD COLUMN IF NOT EXISTS reviewed_by VARCHAR(255),
    ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS review_reason VARCHAR(1000);

CREATE UNIQUE INDEX IF NOT EXISTS uq_initial_stage_allocation
    ON fund_utilizations(disbursement_stage_id) WHERE category = 'STAGE_DISBURSEMENT';
CREATE INDEX IF NOT EXISTS idx_utilization_review_queue
    ON fund_utilizations(application_id, verification_status, created_at DESC);

ALTER TABLE fund_utilizations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON fund_utilizations FROM PUBLIC;
DO $private_utilizations$
DECLARE browser_role TEXT;
BEGIN
    FOREACH browser_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = browser_role) THEN
            EXECUTE format('REVOKE ALL ON fund_utilizations FROM %I', browser_role);
        END IF;
    END LOOP;
END $private_utilizations$;

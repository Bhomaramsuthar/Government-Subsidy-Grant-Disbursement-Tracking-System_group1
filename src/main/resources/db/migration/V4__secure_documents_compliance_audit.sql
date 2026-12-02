-- Secure, private document metadata/versioning, versioned compliance rules,
-- reminder delivery state and append-only operational audit history.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS document_group_id UUID;
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS version_number INTEGER NOT NULL DEFAULT 1;
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS current_version BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS sha256 VARCHAR(64);
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS uploaded_by VARCHAR(100) NOT NULL DEFAULT 'LEGACY_IMPORT';
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS review_status VARCHAR(50) NOT NULL DEFAULT 'UPLOADED';
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS reviewed_by VARCHAR(100);
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP;
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS rejection_reason TEXT;
ALTER TABLE application_documents ADD COLUMN IF NOT EXISTS storage_key VARCHAR(500);
UPDATE application_documents SET document_group_id=id WHERE document_group_id IS NULL;
UPDATE application_documents SET sha256=encode(digest(content,'sha256'),'hex') WHERE sha256 IS NULL;
ALTER TABLE application_documents ALTER COLUMN document_group_id SET NOT NULL;
ALTER TABLE application_documents ALTER COLUMN sha256 SET NOT NULL;
ALTER TABLE application_documents ALTER COLUMN content DROP NOT NULL;
ALTER TABLE application_documents ADD CONSTRAINT ck_document_size_10mb CHECK(file_size>0 AND file_size<=10485760);
CREATE UNIQUE INDEX IF NOT EXISTS uk_application_document_group_version ON application_documents(document_group_id,version_number);
CREATE INDEX IF NOT EXISTS idx_application_document_current ON application_documents(application_id,current_version,uploaded_at DESC);

CREATE TABLE IF NOT EXISTS document_review_history (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), document_id UUID NOT NULL,
 application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
 document_version INTEGER NOT NULL, actor_id VARCHAR(100) NOT NULL,
 actor_role VARCHAR(40) NOT NULL, status VARCHAR(40) NOT NULL,
 reason TEXT NOT NULL, recorded_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_doc_review_document ON document_review_history(document_id,recorded_at DESC);

CREATE TABLE IF NOT EXISTS compliance_requirements (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), version BIGINT,
 application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
 scheme_id UUID, beneficiary_id UUID, template_id UUID,
 scheme_config_version INTEGER NOT NULL DEFAULT 0, title VARCHAR(180),
 submission_instructions TEXT, required_document_types TEXT,
 stage_id UUID, stage_name VARCHAR(120), requirement_type VARCHAR(60) NOT NULL,
 description TEXT, due_date DATE NOT NULL, status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
 mandatory BOOLEAN NOT NULL DEFAULT TRUE, submitted_at TIMESTAMP, verified_at TIMESTAMP,
 remarks TEXT, submitted_by VARCHAR(100), evidence_document_id UUID, verified_by VARCHAR(100),
 created_at TIMESTAMP NOT NULL DEFAULT NOW(), updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS scheme_id UUID;
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS beneficiary_id UUID;
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS template_id UUID;
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS scheme_config_version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS title VARCHAR(180);
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS submission_instructions TEXT;
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS required_document_types VARCHAR(500);
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS stage_name VARCHAR(120);
ALTER TABLE compliance_requirements ADD COLUMN IF NOT EXISTS evidence_document_id UUID;
UPDATE compliance_requirements c SET scheme_id=a.scheme_id,beneficiary_id=a.beneficiary_id,scheme_config_version=a.scheme_config_version,title=COALESCE(c.description,c.requirement_type::text) FROM grant_application a WHERE a.id=c.application_id;
ALTER TABLE compliance_requirements ADD CONSTRAINT fk_compliance_evidence_document FOREIGN KEY(evidence_document_id) REFERENCES application_documents(id) ON DELETE RESTRICT;
CREATE UNIQUE INDEX IF NOT EXISTS uk_compliance_application_template ON compliance_requirements(application_id,template_id) WHERE template_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_compliance_scheme_version ON compliance_requirements(scheme_id,scheme_config_version);
CREATE INDEX IF NOT EXISTS idx_compliance_stage_name ON compliance_requirements(application_id,stage_name);

CREATE TABLE IF NOT EXISTS scheme_compliance_requirements (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), scheme_id UUID NOT NULL REFERENCES schemes(id) ON DELETE RESTRICT,
 scheme_config_version INTEGER NOT NULL, item_key VARCHAR(80) NOT NULL,
 requirement_type VARCHAR(60) NOT NULL, title VARCHAR(180) NOT NULL, description TEXT,
 submission_instructions TEXT, mandatory BOOLEAN NOT NULL DEFAULT TRUE,
 due_days_after_submission INTEGER NOT NULL CHECK(due_days_after_submission BETWEEN 0 AND 3650),
 required_document_types VARCHAR(500), stage_name VARCHAR(120), configured_by VARCHAR(100) NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT NOW(),
 CONSTRAINT uk_scheme_compliance_version_key UNIQUE(scheme_id,scheme_config_version,item_key)
);
CREATE INDEX IF NOT EXISTS idx_scheme_compliance_active ON scheme_compliance_requirements(scheme_id,scheme_config_version);

CREATE TABLE IF NOT EXISTS compliance_reminder_logs (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), requirement_id UUID NOT NULL,
 reminder_type VARCHAR(60) NOT NULL, sent_at TIMESTAMP NOT NULL DEFAULT NOW(), message TEXT,
 scheduled_date DATE NOT NULL, recipient VARCHAR(100), delivery_status VARCHAR(30) NOT NULL DEFAULT 'IN_APP_QUEUED',
 delivery_attempt_count INTEGER NOT NULL DEFAULT 0, last_delivery_attempt_at TIMESTAMP,
 delivered_at TIMESTAMP, failure_reason TEXT,
 CONSTRAINT uk_compliance_reminder_schedule UNIQUE(requirement_id,reminder_type,scheduled_date)
);

ALTER TABLE compliance_reminder_logs ADD COLUMN IF NOT EXISTS scheduled_date DATE;
ALTER TABLE compliance_reminder_logs ADD COLUMN IF NOT EXISTS recipient VARCHAR(100);
ALTER TABLE compliance_reminder_logs ADD COLUMN IF NOT EXISTS delivery_status VARCHAR(30) NOT NULL DEFAULT 'IN_APP_QUEUED';
ALTER TABLE compliance_reminder_logs ADD COLUMN IF NOT EXISTS delivery_attempt_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE compliance_reminder_logs ADD COLUMN IF NOT EXISTS last_delivery_attempt_at TIMESTAMP;
ALTER TABLE compliance_reminder_logs ADD COLUMN IF NOT EXISTS delivered_at TIMESTAMP;
ALTER TABLE compliance_reminder_logs ADD COLUMN IF NOT EXISTS failure_reason TEXT;
UPDATE compliance_reminder_logs SET scheduled_date=sent_at::date WHERE scheduled_date IS NULL;
ALTER TABLE compliance_reminder_logs ALTER COLUMN scheduled_date SET NOT NULL;
DO $$ DECLARE c RECORD; BEGIN
 FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='compliance_reminder_logs'::regclass AND contype='u' LOOP
  EXECUTE format('ALTER TABLE compliance_reminder_logs DROP CONSTRAINT %I',c.conname);
 END LOOP;
END $$;
ALTER TABLE compliance_reminder_logs ADD CONSTRAINT uk_compliance_reminder_schedule UNIQUE(requirement_id,reminder_type,scheduled_date);

CREATE TABLE IF NOT EXISTS non_compliance_flags (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
 stage_id UUID, requirement_id UUID NOT NULL, flag_type VARCHAR(80), severity VARCHAR(20) NOT NULL,
 reason TEXT, status VARCHAR(30) NOT NULL DEFAULT 'OPEN', created_at TIMESTAMP NOT NULL DEFAULT NOW(),
 resolved_at TIMESTAMP, resolved_by VARCHAR(100)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_non_compliance_single_open ON non_compliance_flags(requirement_id) WHERE status IN ('OPEN','UNDER_REVIEW');

CREATE TABLE IF NOT EXISTS operational_audit_events (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), actor_id VARCHAR(100) NOT NULL,
 actor_role VARCHAR(40) NOT NULL, action VARCHAR(80) NOT NULL, resource_type VARCHAR(60) NOT NULL,
 resource_id UUID NOT NULL, application_id UUID, correlation_id VARCHAR(100) NOT NULL,
 outcome VARCHAR(30) NOT NULL, reason TEXT, safe_details TEXT,
 occurred_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_operational_audit_resource ON operational_audit_events(resource_type,resource_id,occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_operational_audit_correlation ON operational_audit_events(correlation_id);
CREATE OR REPLACE FUNCTION reject_audit_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Audit records are append-only'; END; $$;
DROP TRIGGER IF EXISTS trg_audit_events_immutable ON operational_audit_events;
CREATE TRIGGER trg_audit_events_immutable BEFORE UPDATE OR DELETE ON operational_audit_events FOR EACH ROW EXECUTE FUNCTION reject_audit_mutation();


-- The Spring service authenticates these reads and writes. The browser's
-- Supabase Data API roles must never be able to bypass the application.
DO $private_records$
DECLARE
    relation_name text;
    api_role text;
BEGIN
    FOREACH relation_name IN ARRAY ARRAY[
        'application_documents', 'document_review_history', 'scheme_compliance_requirements',
        'compliance_requirements', 'compliance_reminder_logs', 'non_compliance_flags',
        'beneficiary_notifications', 'operational_audit_events'
    ] LOOP
        EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM PUBLIC', relation_name);
        FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = api_role) THEN
                EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM %I', relation_name, api_role);
            END IF;
        END LOOP;
    END LOOP;
END
$private_records$;

-- =============================================================================
-- SGDTS: Government Subsidy & Grant Disbursement Tracking System
-- Supabase PostgreSQL Schema Initialization & Seed Script
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- 1. Schemes Table
CREATE TABLE IF NOT EXISTS schemes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL,
    description TEXT,
    status VARCHAR(50) NOT NULL DEFAULT 'DRAFT',
    min_grant_amount NUMERIC(19, 2) NOT NULL,
    max_grant_amount NUMERIC(19, 2) NOT NULL,
    config_version INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Eligibility Criteria Table
CREATE TABLE IF NOT EXISTS eligibility_criteria (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    scheme_id UUID NOT NULL REFERENCES schemes(id) ON DELETE CASCADE,
    criterion_id VARCHAR(255) NOT NULL,
    type VARCHAR(50) NOT NULL,
    expected_value VARCHAR(255),
    weight NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    mandatory BOOLEAN NOT NULL DEFAULT FALSE,
    description TEXT
);

-- 3. Routing Rules Table
CREATE TABLE IF NOT EXISTS routing_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    scheme_id UUID NOT NULL REFERENCES schemes(id) ON DELETE CASCADE,
    min_score NUMERIC(10, 2) NOT NULL,
    max_score NUMERIC(10, 2) NOT NULL,
    min_grant_amount NUMERIC(19, 2) NOT NULL,
    max_grant_amount NUMERIC(19, 2)
);

-- 3a. Routing Rule Stages (Collection Table)
CREATE TABLE IF NOT EXISTS routing_rule_stages (
    routing_rule_id UUID NOT NULL REFERENCES routing_rules(id) ON DELETE CASCADE,
    stage VARCHAR(255) NOT NULL
);

-- 4. Beneficiaries Table
CREATE TABLE IF NOT EXISTS beneficiaries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    phone VARCHAR(50) NOT NULL,
    address TEXT NOT NULL,
    district VARCHAR(100) NOT NULL,
    state VARCHAR(100) NOT NULL,
    date_of_birth DATE NOT NULL,
    profile_status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 5. Grant Applications Table
CREATE TABLE IF NOT EXISTS grant_application (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version BIGINT DEFAULT 0,
    reference_number VARCHAR(255) NOT NULL UNIQUE,
    beneficiary_id UUID NOT NULL,
    scheme_id UUID NOT NULL,
    scheme_config_version INT NOT NULL DEFAULT 0,
    requested_amount NUMERIC(19, 2) NOT NULL,
    eligibility_data TEXT,
    status VARCHAR(50) NOT NULL DEFAULT 'DRAFT',
    submitted_at TIMESTAMP,
    eligibility_assessment_id UUID,
    current_verification_stage VARCHAR(100),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 5a. Application Status History (Collection Table)
CREATE TABLE IF NOT EXISTS application_status_history (
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE CASCADE,
    history_entry VARCHAR(255) NOT NULL
);

-- 6. Eligibility Assessments Table
CREATE TABLE IF NOT EXISTS eligibility_assessments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id UUID NOT NULL,
    scheme_id UUID NOT NULL,
    scheme_config_version INT NOT NULL,
    outcome VARCHAR(50) NOT NULL,
    total_score NUMERIC(19, 4) NOT NULL,
    max_possible_score NUMERIC(19, 4) NOT NULL,
    normalized_score NUMERIC(10, 2) NOT NULL,
    assessment_details TEXT,
    assessed_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 7. Verification Workflows Table
CREATE TABLE IF NOT EXISTS verification_workflows (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version BIGINT DEFAULT 0,
    application_id UUID NOT NULL,
    scheme_id UUID NOT NULL,
    current_stage_index INT NOT NULL DEFAULT 0,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    final_decision VARCHAR(50),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP
);

-- 7a. Workflow Stages (Collection Table)
CREATE TABLE IF NOT EXISTS workflow_stages (
    workflow_id UUID NOT NULL REFERENCES verification_workflows(id) ON DELETE CASCADE,
    stage_name VARCHAR(100) NOT NULL
);

-- 8. Verification Tasks Table
CREATE TABLE IF NOT EXISTS verification_tasks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version BIGINT DEFAULT 0,
    workflow_id UUID NOT NULL REFERENCES verification_workflows(id) ON DELETE CASCADE,
    application_id UUID NOT NULL,
    stage VARCHAR(50) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    assigned_officer_id VARCHAR(255),
    assigned_officer_type VARCHAR(40),
    assigned_at TIMESTAMP,
    due_at TIMESTAMP,
    completed_at TIMESTAMP,
    decision VARCHAR(50),
    comments TEXT,
    escalation_level VARCHAR(50) NOT NULL DEFAULT 'NONE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 8a. Task Escalation History (Collection Table)
CREATE TABLE IF NOT EXISTS task_escalation_history (
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE CASCADE,
    escalation_entry VARCHAR(255) NOT NULL
);

-- =============================================================================
-- Initial Seed Data: Schemes & Citizen Demographics
-- =============================================================================

INSERT INTO schemes (id, name, description, status, min_grant_amount, max_grant_amount, config_version, created_at, updated_at)
VALUES 
('e1a2b3c4-0001-4000-8000-000000000001', 'PM Kisan Samman Nidhi Subsidy', 'Direct income support for small and marginal landholding farmer families across all districts.', 'ACTIVE', 6000.00, 6000.00, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('e1a2b3c4-0002-4000-8000-000000000002', 'National Solar Rooftop Subsidy Grant', 'Financial assistance subsidy for domestic rooftop solar photovoltaic system installation.', 'ACTIVE', 30000.00, 78000.00, 2, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('e1a2b3c4-0003-4000-8000-000000000003', 'Rural Youth Micro-Enterprise Seed Grant', 'Seed capital endowment to support unemployed rural youth starting village enterprises.', 'ACTIVE', 25000.00, 100000.00, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (id) DO NOTHING;

-- Criteria for PM Kisan
INSERT INTO eligibility_criteria (scheme_id, criterion_id, type, expected_value, weight, mandatory, description)
VALUES
('e1a2b3c4-0001-4000-8000-000000000001', 'LAND_HOLDING_HECTARES', 'NUMERIC_MAX', '2.0', 30.00, TRUE, 'Cultivable agricultural landholding must be 2.0 hectares or less'),
('e1a2b3c4-0001-4000-8000-000000000001', 'ANNUAL_INCOME', 'NUMERIC_MAX', '300000', 40.00, TRUE, 'Annual family gross income must not exceed ₹3,00,000'),
('e1a2b3c4-0001-4000-8000-000000000001', 'IS_INSTITUTIONAL_LANDHOLDER', 'BOOLEAN', 'false', 30.00, TRUE, 'Applicant must not belong to institutional landholder category');

-- Routing for PM Kisan
INSERT INTO routing_rules (id, scheme_id, min_score, max_score, min_grant_amount, max_grant_amount)
VALUES ('c1111111-0001-4000-8000-000000000001', 'e1a2b3c4-0001-4000-8000-000000000001', 60.00, 100.00, 1000.00, 6000.00);

INSERT INTO routing_rule_stages (routing_rule_id, stage)
VALUES 
('c1111111-0001-4000-8000-000000000001', 'INITIAL_REVIEW'),
('c1111111-0001-4000-8000-000000000001', 'FIELD_VERIFICATION'),
('c1111111-0001-4000-8000-000000000001', 'FINANCE_REVIEW');

-- Seed Citizen Beneficiaries
INSERT INTO beneficiaries (id, full_name, email, phone, address, district, state, date_of_birth, profile_status, created_at, updated_at)
VALUES 
('b1111111-0001-4000-8000-000000000001', 'Ramesh Kumar Verma', 'ramesh.verma@example.com', '+91 9876543210', 'Plot 42, Village Rampur, Tehsil Sadar', 'Varanasi', 'Uttar Pradesh', '1988-06-14', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
('b1111111-0002-4000-8000-000000000002', 'Sunita Devi Yadav', 'sunita.yadav@example.com', '+91 9812345678', 'H.No 12, Ward 4, Shiv Nagar', 'Jaipur', 'Rajasthan', '1992-11-22', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (id) DO NOTHING;




-- 9. Officer determinations on verification tasks
CREATE TABLE IF NOT EXISTS verification_decisions (
                                                      id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id      UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE CASCADE,
    decision     VARCHAR(10) NOT NULL CHECK (decision IN ('APPROVE','REJECT','RETURN','FLAG')),
    remarks      TEXT,
    decided_by   VARCHAR(100) NOT NULL,
    decided_at   TIMESTAMP NOT NULL DEFAULT NOW(),
    created_at   TIMESTAMP NOT NULL DEFAULT NOW(),
    version      BIGINT NOT NULL DEFAULT 0
    );

-- 9a. Staged disbursement plans and tranches used by the SGDTS internal workflow
CREATE TABLE IF NOT EXISTS disbursement_plans (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), version BIGINT NOT NULL DEFAULT 0,
    application_id UUID NOT NULL REFERENCES grant_application(id),
    total_sanctioned_amount NUMERIC(19,2) NOT NULL CHECK (total_sanctioned_amount > 0),
    plan_status VARCHAR(30) NOT NULL DEFAULT 'DRAFT', notes TEXT, created_by VARCHAR(255), updated_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT NOW(), updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE TABLE IF NOT EXISTS disbursement_stages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), version BIGINT NOT NULL DEFAULT 0,
    plan_id UUID NOT NULL REFERENCES disbursement_plans(id), stage_number INT NOT NULL CHECK (stage_number > 0),
    stage_name VARCHAR(255) NOT NULL, amount NUMERIC(19,2) NOT NULL CHECK (amount > 0), scheduled_date DATE,
    release_condition TEXT, status VARCHAR(30) NOT NULL DEFAULT 'SCHEDULED', released_at TIMESTAMP,
    notes TEXT, created_at TIMESTAMP NOT NULL DEFAULT NOW(), updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_disbursement_stage_number UNIQUE(plan_id, stage_number)
);
CREATE TABLE IF NOT EXISTS supplementary_sanctions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_id UUID NOT NULL REFERENCES disbursement_plans(id),
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    sanction_reference VARCHAR(255) NOT NULL UNIQUE,
    reason TEXT NOT NULL,
    approved_by VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Internal simulated payment batches. These records never represent real PFMS transactions.
CREATE TABLE IF NOT EXISTS payment_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), version BIGINT NOT NULL DEFAULT 0,
    batch_reference VARCHAR(255) NOT NULL UNIQUE, status VARCHAR(40) NOT NULL DEFAULT 'DRAFT',
    total_amount NUMERIC(19,2) NOT NULL CHECK (total_amount > 0),
    created_at TIMESTAMP NOT NULL DEFAULT NOW(), processed_at TIMESTAMP
);
CREATE TABLE IF NOT EXISTS payment_jobs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), version BIGINT NOT NULL DEFAULT 0,
    batch_id UUID NOT NULL REFERENCES payment_batches(id), stage_id UUID NOT NULL UNIQUE REFERENCES disbursement_stages(id),
    application_id UUID NOT NULL REFERENCES grant_application(id), beneficiary_id UUID NOT NULL REFERENCES beneficiaries(id),
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0), status VARCHAR(30) NOT NULL DEFAULT 'QUEUED',
    attempt_count INT NOT NULL DEFAULT 0, transaction_reference VARCHAR(255), gateway_message TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(), processed_at TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_payment_jobs_batch ON payment_jobs(batch_id);
CREATE INDEX IF NOT EXISTS idx_payment_jobs_application ON payment_jobs(application_id);

-- Decision notices are durably queued; a configured departmental SMS provider is required for delivery.
CREATE TABLE IF NOT EXISTS beneficiary_notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id UUID NOT NULL REFERENCES grant_application(id),
    beneficiary_id UUID NOT NULL REFERENCES beneficiaries(id),
    recipient_phone VARCHAR(255) NOT NULL,
    template_code VARCHAR(100) NOT NULL,
    message_body TEXT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'QUEUED',
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    sent_at TIMESTAMP,
    provider_reference VARCHAR(255),
    failure_reason TEXT
);
CREATE INDEX IF NOT EXISTS idx_beneficiary_notifications_application ON beneficiary_notifications(application_id, created_at DESC);

-- Functional role is captured at task assignment for clear audit and routing context.
ALTER TABLE verification_tasks ADD COLUMN IF NOT EXISTS assigned_officer_type VARCHAR(40);

-- 10. Actual DBT payments for each disbursement stage (legacy reconciliation records)
CREATE TABLE IF NOT EXISTS disbursement_transactions (
                                                         id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    stage_id         UUID NOT NULL REFERENCES disbursement_stages(id) ON DELETE CASCADE,
    application_id   UUID NOT NULL REFERENCES grant_application(id),
    beneficiary_id   UUID NOT NULL REFERENCES beneficiaries(id),
    amount           NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    transaction_ref  VARCHAR(60) UNIQUE,
    payment_mode     VARCHAR(20) NOT NULL DEFAULT 'DBT',
    status           VARCHAR(20) NOT NULL DEFAULT 'INITIATED'
    CHECK (status IN ('INITIATED','PROCESSING','SUCCESS','FAILED','REVERSED')),
    failure_reason   VARCHAR(255),
    initiated_at     TIMESTAMP NOT NULL DEFAULT NOW(),
    completed_at     TIMESTAMP,
    created_by       VARCHAR(100),
    created_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMP NOT NULL DEFAULT NOW(),
    version          BIGINT NOT NULL DEFAULT 0
    );

-- 11. PFMS reconciliation of each transaction
CREATE TABLE IF NOT EXISTS pfms_reconciliations (
                                                    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id  UUID NOT NULL REFERENCES disbursement_transactions(id) ON DELETE CASCADE,
    pfms_reference  VARCHAR(60),
    pfms_status     VARCHAR(20) NOT NULL DEFAULT 'PENDING'
    CHECK (pfms_status IN ('PENDING','MATCHED','MISMATCH','FAILED')),
    reconciled_at   TIMESTAMP,
    remarks         TEXT,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    version         BIGINT NOT NULL DEFAULT 0
    );

-- 12. Global audit trail
CREATE TABLE IF NOT EXISTS audit_logs (
                                          id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor        VARCHAR(100),
    actor_role   VARCHAR(20),
    action       VARCHAR(60) NOT NULL,
    entity_type  VARCHAR(40),
    entity_id    UUID,
    details      TEXT,
    created_at   TIMESTAMP NOT NULL DEFAULT NOW()
    );

-- Indexes
CREATE INDEX IF NOT EXISTS idx_vdec_task      ON verification_decisions(task_id);
CREATE INDEX IF NOT EXISTS idx_dtx_stage      ON disbursement_transactions(stage_id);
CREATE INDEX IF NOT EXISTS idx_dtx_app        ON disbursement_transactions(application_id);
CREATE INDEX IF NOT EXISTS idx_pfms_tx        ON pfms_reconciliations(transaction_id);
CREATE INDEX IF NOT EXISTS idx_audit_entity   ON audit_logs(entity_type, entity_id);



-- Supporting files submitted by beneficiaries for officer verification.
-- File contents are held in PostgreSQL bytea so the attachment remains linked
-- to its application and is included in the normal database backup policy.
CREATE TABLE IF NOT EXISTS application_documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE CASCADE,
    beneficiary_id UUID NOT NULL,
    document_type VARCHAR(120) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    file_size BIGINT NOT NULL,
    content BYTEA NOT NULL,
    notes TEXT,
    uploaded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_application_documents_application
    ON application_documents(application_id, uploaded_at DESC);
-- Phase 3 officer workspaces: repeatable checklist templates, visit records,
-- immutable field reports, district recommendations, audit events and inbox.
CREATE TABLE IF NOT EXISTS officer_profiles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    officer_id VARCHAR(100) NOT NULL UNIQUE,
    display_name VARCHAR(160) NOT NULL,
    officer_type VARCHAR(40) NOT NULL,
    state_code VARCHAR(3) NOT NULL,
    district_code VARCHAR(8) NOT NULL,
    block_code VARCHAR(12),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_officer_jurisdiction ON officer_profiles(state_code,district_code,block_code);
CREATE INDEX IF NOT EXISTS idx_officer_active_type ON officer_profiles(active,officer_type);

CREATE TABLE IF NOT EXISTS scheme_verification_requirements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    scheme_id UUID NOT NULL REFERENCES schemes(id) ON DELETE CASCADE,
    item_key VARCHAR(80) NOT NULL,
    requirement_name VARCHAR(180) NOT NULL,
    description TEXT,
    instructions TEXT,
    mandatory BOOLEAN NOT NULL DEFAULT TRUE,
    configured_by VARCHAR(100) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_scheme_verification_requirement UNIQUE(scheme_id,item_key)
);
CREATE TABLE IF NOT EXISTS verification_checklist_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE CASCADE,
    item_key VARCHAR(80) NOT NULL,
    requirement_name VARCHAR(180) NOT NULL,
    description TEXT,
    instructions TEXT,
    mandatory BOOLEAN NOT NULL DEFAULT TRUE,
    result VARCHAR(30),
    officer_remarks TEXT,
    evidence_reference VARCHAR(500),
    verified_at TIMESTAMP,
    updated_by VARCHAR(100) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_checklist_task_key UNIQUE(task_id,item_key)
);
CREATE TABLE IF NOT EXISTS verification_field_visits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE CASCADE,
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE CASCADE,
    officer_id VARCHAR(100) NOT NULL,
    scheduled_at TIMESTAMP NOT NULL,
    location VARCHAR(500) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'SCHEDULED',
    observations TEXT,
    beneficiary_available BOOLEAN NOT NULL DEFAULT FALSE,
    documents_physically_verified BOOLEAN NOT NULL DEFAULT FALSE,
    evidence_references TEXT,
    follow_up_requirements TEXT,
    recorded_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_field_visit_task ON verification_field_visits(task_id,scheduled_at);
CREATE TABLE IF NOT EXISTS verification_reports (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE RESTRICT,
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
    beneficiary_id UUID NOT NULL REFERENCES beneficiaries(id) ON DELETE RESTRICT,
    report_version INTEGER NOT NULL CHECK(report_version>0),
    submitted_by VARCHAR(100) NOT NULL,
    outcome VARCHAR(40) NOT NULL,
    findings TEXT NOT NULL,
    observations TEXT,
    document_verification_results TEXT,
    evidence_references TEXT,
    recommendation TEXT,
    additional_information_required TEXT,
    officer_declaration BOOLEAN NOT NULL,
    submitted_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_verification_report_version UNIQUE(task_id,report_version)
);
CREATE INDEX IF NOT EXISTS idx_verification_report_app ON verification_reports(application_id,submitted_at DESC);
CREATE TABLE IF NOT EXISTS district_review_decisions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE RESTRICT,
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
    report_id UUID NOT NULL REFERENCES verification_reports(id) ON DELETE RESTRICT,
    reviewer_officer_id VARCHAR(100) NOT NULL,
    action VARCHAR(50) NOT NULL,
    reason TEXT NOT NULL,
    recorded_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_district_review_app ON district_review_decisions(application_id,recorded_at DESC);
CREATE TABLE IF NOT EXISTS verification_audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE RESTRICT,
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
    actor_id VARCHAR(100) NOT NULL,
    actor_role VARCHAR(40) NOT NULL,
    action VARCHAR(60) NOT NULL,
    resource_type VARCHAR(40),
    resource_id UUID,
    reason TEXT,
    outcome TEXT,
    occurred_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_verification_audit_task ON verification_audit_events(task_id,occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_verification_audit_app ON verification_audit_events(application_id,occurred_at DESC);
CREATE TABLE IF NOT EXISTS officer_notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    officer_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    message VARCHAR(240) NOT NULL,
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE CASCADE,
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE CASCADE,
    read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_officer_notification_inbox ON officer_notifications(officer_id,created_at DESC);

CREATE TABLE IF NOT EXISTS verification_evidence (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES verification_tasks(id) ON DELETE RESTRICT,
    application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
    officer_id VARCHAR(100) NOT NULL,
    evidence_type VARCHAR(120) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    file_size BIGINT NOT NULL CHECK(file_size > 0 AND file_size <= 10485760),
    content BYTEA NOT NULL,
    notes TEXT,
    uploaded_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_verification_evidence_task ON verification_evidence(task_id,uploaded_at DESC);

-- Phase 5: secure document versions, compliance configuration, reminders and audit.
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
 created_at TIMESTAMP NOT NULL DEFAULT NOW(), updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
 CONSTRAINT fk_compliance_evidence_document FOREIGN KEY(evidence_document_id) REFERENCES application_documents(id) ON DELETE RESTRICT
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_compliance_application_template ON compliance_requirements(application_id,template_id) WHERE template_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_compliance_scheme_version ON compliance_requirements(scheme_id,scheme_config_version);
CREATE INDEX IF NOT EXISTS idx_compliance_stage_name ON compliance_requirements(application_id,stage_name);
CREATE INDEX IF NOT EXISTS idx_compliance_due_status ON compliance_requirements(due_date,status);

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
CREATE INDEX IF NOT EXISTS idx_compliance_reminder_requirement ON compliance_reminder_logs(requirement_id,scheduled_date DESC);

CREATE TABLE IF NOT EXISTS non_compliance_flags (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), application_id UUID NOT NULL REFERENCES grant_application(id) ON DELETE RESTRICT,
 stage_id UUID, requirement_id UUID NOT NULL, flag_type VARCHAR(80), severity VARCHAR(20) NOT NULL,
 reason TEXT, status VARCHAR(30) NOT NULL DEFAULT 'OPEN', created_at TIMESTAMP NOT NULL DEFAULT NOW(),
 resolved_at TIMESTAMP, resolved_by VARCHAR(100)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_non_compliance_single_open ON non_compliance_flags(requirement_id) WHERE status IN ('OPEN','UNDER_REVIEW');
CREATE INDEX IF NOT EXISTS idx_non_compliance_application ON non_compliance_flags(application_id,created_at DESC);

CREATE TABLE IF NOT EXISTS operational_audit_events (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(), actor_id VARCHAR(100) NOT NULL,
 actor_role VARCHAR(40) NOT NULL, action VARCHAR(80) NOT NULL, resource_type VARCHAR(60) NOT NULL,
 resource_id UUID NOT NULL, application_id UUID, correlation_id VARCHAR(100) NOT NULL,
 outcome VARCHAR(30) NOT NULL, reason TEXT, safe_details TEXT, occurred_at TIMESTAMP NOT NULL DEFAULT NOW()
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

-- Approval snapshots belong to the sanctioning authority. Finance only records validation.
CREATE TABLE IF NOT EXISTS sanction_orders (
    id uuid PRIMARY KEY,
    version bigint,
    application_id uuid NOT NULL UNIQUE REFERENCES grant_application(id),
    task_id uuid NOT NULL UNIQUE REFERENCES verification_tasks(id),
    order_reference varchar(255) NOT NULL UNIQUE,
    application_reference varchar(255) NOT NULL,
    beneficiary_name varchar(255) NOT NULL,
    scheme_name varchar(255) NOT NULL,
    sanctioned_amount numeric(19,2) NOT NULL CHECK (sanctioned_amount > 0),
    sanctioned_by varchar(255) NOT NULL,
    sanctioned_at timestamp NOT NULL,
    remarks text NOT NULL,
    decision varchar(255) NOT NULL CHECK (decision='APPROVE'),
    resulting_status varchar(255) NOT NULL CHECK (resulting_status='APPROVED'),
    validated_by varchar(255),
    validated_at timestamp,
    CHECK ((validated_by IS NULL) = (validated_at IS NULL)),
    CHECK (lower(validated_by) <> lower(sanctioned_by))
);
ALTER TABLE sanction_orders ENABLE ROW LEVEL SECURITY;

-- New tasks reconcile a source order while preserving the original, completed workflow.
ALTER TABLE verification_tasks ADD COLUMN IF NOT EXISTS historical_order_review boolean NOT NULL DEFAULT false;
CREATE UNIQUE INDEX IF NOT EXISTS uq_historical_order_task ON verification_tasks(application_id,stage) WHERE historical_order_review;
ALTER TABLE sanction_orders ADD COLUMN IF NOT EXISTS recorded_by varchar(255);
ALTER TABLE sanction_orders ADD COLUMN IF NOT EXISTS recorded_at timestamp;
ALTER TABLE sanction_orders ADD COLUMN IF NOT EXISTS existing_plan boolean NOT NULL DEFAULT false;
DO $$
DECLARE browser_role text;
BEGIN
    FOREACH browser_role IN ARRAY ARRAY['anon','authenticated'] LOOP
        IF EXISTS (SELECT FROM pg_roles WHERE rolname=browser_role) THEN
            EXECUTE format('REVOKE ALL PRIVILEGES ON public.sanction_orders FROM %I', browser_role);
        END IF;
    END LOOP;
END $$;
REVOKE ALL PRIVILEGES ON public.sanction_orders FROM PUBLIC;

-- Monetary records remain in place. Summaries are reconstructed from the original jobs.
ALTER TABLE disbursement_plans ADD COLUMN IF NOT EXISTS activated_at timestamp;
ALTER TABLE disbursement_plans ADD COLUMN IF NOT EXISTS completed_at timestamp;
CREATE UNIQUE INDEX IF NOT EXISTS uq_open_plan_per_application ON disbursement_plans(application_id)
    WHERE plan_status IN ('DRAFT','ACTIVE');
ALTER TABLE payment_jobs ADD COLUMN IF NOT EXISTS updated_at timestamp;
CREATE UNIQUE INDEX IF NOT EXISTS uq_internal_transaction_reference ON payment_jobs(transaction_reference)
    WHERE transaction_reference IS NOT NULL;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS created_by varchar(255);
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS transaction_count integer;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS successful_transactions integer NOT NULL DEFAULT 0;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS failed_transactions integer NOT NULL DEFAULT 0;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS successful_amount numeric(19,2);
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS failed_amount numeric(19,2);
UPDATE payment_batches b SET transaction_count=t.n, successful_transactions=t.ok, failed_transactions=t.failed,
    successful_amount=t.paid, failed_amount=t.unpaid
FROM (SELECT batch_id, count(*) n, count(*) FILTER (WHERE status='SUCCESS') ok,
             count(*) FILTER (WHERE status='FAILED') failed,
             coalesce(sum(amount) FILTER (WHERE status='SUCCESS'),0) paid,
             coalesce(sum(amount) FILTER (WHERE status='FAILED'),0) unpaid FROM payment_jobs GROUP BY batch_id) t
WHERE b.id=t.batch_id AND b.transaction_count IS NULL;
-- Older Hibernate-generated PostgreSQL schemas may have a check enumerating the original batch states.
DO $$
DECLARE c record;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='payment_batches'::regclass AND contype='c'
            AND array_length(conkey,1)=1 AND pg_get_constraintdef(oid) LIKE '%PARTIALLY_PROCESSED%' LOOP
        EXECUTE format('ALTER TABLE payment_batches DROP CONSTRAINT %I',c.conname);
    END LOOP;
    ALTER TABLE payment_batches ADD CONSTRAINT ck_internal_batch_status CHECK
        (status IN ('DRAFT','VALIDATED','PROCESSING','PARTIALLY_PROCESSED','PARTIALLY_FAILED','COMPLETED','FAILED','CANCELLED'));
END $$;

-- Stage allocations and payment records are writable only via the server's authenticated workflow.
DO $$
DECLARE relation_name text; browser_role text;
BEGIN
    IF to_regclass('public.fund_utilizations') IS NOT NULL THEN
        CREATE UNIQUE INDEX IF NOT EXISTS uq_initial_stage_allocation ON fund_utilizations(disbursement_stage_id)
            WHERE category='STAGE_DISBURSEMENT';
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_utilization_amount' AND conrelid='fund_utilizations'::regclass) THEN
            ALTER TABLE fund_utilizations ADD CONSTRAINT ck_utilization_amount
                CHECK (amount_utilized >= 0 AND amount_utilized <= amount_disbursed);
        END IF;
    END IF;
    FOREACH relation_name IN ARRAY ARRAY['disbursement_plans','disbursement_stages','payment_jobs','payment_batches','fund_utilizations','supplementary_sanctions'] LOOP
        IF to_regclass('public.' || relation_name) IS NULL THEN CONTINUE; END IF;
        EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM PUBLIC', relation_name);
        FOREACH browser_role IN ARRAY ARRAY['anon','authenticated'] LOOP
            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=browser_role) THEN
                EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM %I', relation_name,browser_role);
            END IF;
        END LOOP;
    END LOOP;
END $$;

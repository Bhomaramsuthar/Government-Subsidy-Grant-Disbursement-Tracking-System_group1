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

-- Officer-collected supporting evidence is stored against the assigned task.
-- Access is always authorized through the task assignment in the API.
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

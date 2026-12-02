CREATE TABLE IF NOT EXISTS analytics_jurisdictions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    state_code varchar(3) NOT NULL,
    district_code varchar(8) NOT NULL,
    state_name varchar(100) NOT NULL,
    district_name varchar(100) NOT NULL,
    CONSTRAINT uk_analytics_jurisdiction_labels UNIQUE (state_name, district_name)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_analytics_jurisdiction_codes
    ON analytics_jurisdictions ((upper(trim(state_code))), (upper(trim(district_code))));
CREATE UNIQUE INDEX IF NOT EXISTS uk_analytics_jurisdiction_normalized_labels
    ON analytics_jurisdictions ((lower(trim(state_name))), (lower(trim(district_name))));

CREATE INDEX IF NOT EXISTS idx_analytics_application_cohort
    ON grant_application ((coalesce(submitted_at, created_at)));
CREATE INDEX IF NOT EXISTS idx_analytics_application_scheme_cohort
    ON grant_application (scheme_id, (coalesce(submitted_at, created_at)));
CREATE INDEX IF NOT EXISTS idx_analytics_application_beneficiary
    ON grant_application (beneficiary_id);
CREATE INDEX IF NOT EXISTS idx_analytics_beneficiary_jurisdiction
    ON beneficiaries ((coalesce(nullif(lower(trim(state)), ''), 'Unspecified')),
                      (coalesce(nullif(lower(trim(district)), ''), 'Unspecified')));
CREATE INDEX IF NOT EXISTS idx_analytics_task_assignment
    ON verification_tasks ((lower(assigned_officer_id)), stage, application_id);
CREATE INDEX IF NOT EXISTS idx_analytics_task_application
    ON verification_tasks (application_id, stage);
CREATE INDEX IF NOT EXISTS idx_analytics_plan_application
    ON disbursement_plans (application_id);
CREATE INDEX IF NOT EXISTS idx_analytics_supplementary_plan
    ON supplementary_sanctions (plan_id);

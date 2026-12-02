ALTER TABLE user_accounts ADD COLUMN IF NOT EXISTS pending_activation BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE officer_profiles ADD COLUMN IF NOT EXISTS availability VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE';
ALTER TABLE officer_profiles ADD COLUMN IF NOT EXISTS mobile VARCHAR(32);
ALTER TABLE officer_profiles ADD COLUMN IF NOT EXISTS designation VARCHAR(120);
ALTER TABLE officer_profiles ADD COLUMN IF NOT EXISTS department VARCHAR(120);
ALTER TABLE officer_profiles ADD COLUMN IF NOT EXISTS supervisor_id UUID REFERENCES user_accounts(id);
ALTER TABLE officer_profiles ADD COLUMN IF NOT EXISTS effective_from DATE;
ALTER TABLE analytics_jurisdictions ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE UNIQUE INDEX IF NOT EXISTS uk_user_account_staff_normalized
    ON user_accounts (lower(trim(officer_id))) WHERE officer_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_officer_profile_staff_normalized ON officer_profiles (lower(trim(officer_id)));
CREATE INDEX IF NOT EXISTS idx_accounts_role_status ON user_accounts (role, active, pending_activation);
CREATE INDEX IF NOT EXISTS idx_officer_supervisor ON officer_profiles (supervisor_id);
CREATE INDEX IF NOT EXISTS idx_officer_availability ON officer_profiles (availability, effective_from);
CREATE INDEX IF NOT EXISTS idx_verification_officer_workload ON verification_tasks (lower(assigned_officer_id), status, due_at);

ALTER TABLE officer_profiles ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON officer_profiles FROM PUBLIC;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE, TRIGGER ON analytics_jurisdictions FROM PUBLIC;
DO $$
DECLARE api_role TEXT;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = api_role) THEN
            EXECUTE format('REVOKE ALL ON officer_profiles FROM %I', api_role);
            EXECUTE format('REVOKE INSERT, UPDATE, DELETE, TRUNCATE, TRIGGER ON analytics_jurisdictions FROM %I', api_role);
        END IF;
    END LOOP;
END $$;

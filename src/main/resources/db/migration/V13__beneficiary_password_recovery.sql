-- Install the existing Spring Security account/session schema for database-managed deployments.
CREATE TABLE IF NOT EXISTS user_accounts (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(40) NOT NULL,
    officer_id VARCHAR(100),
    beneficiary_id UUID REFERENCES beneficiaries(id),
    active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);
CREATE TABLE IF NOT EXISTS user_sessions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES user_accounts(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_user_sessions_user_id ON user_sessions(user_id);
ALTER TABLE user_accounts ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_sessions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON user_accounts, user_sessions FROM PUBLIC;
DO $$
DECLARE api_role TEXT;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = api_role) THEN
            EXECUTE format('REVOKE ALL ON user_accounts, user_sessions FROM %I', api_role);
        END IF;
    END LOOP;
END $$;

ALTER TABLE user_accounts ADD COLUMN IF NOT EXISTS password_reset_hash VARCHAR(64);
ALTER TABLE user_accounts ADD COLUMN IF NOT EXISTS password_reset_requested_at TIMESTAMP;
ALTER TABLE user_accounts ADD COLUMN IF NOT EXISTS password_reset_expires_at TIMESTAMP;
CREATE UNIQUE INDEX IF NOT EXISTS idx_account_password_reset_hash ON user_accounts(password_reset_hash);

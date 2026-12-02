CREATE INDEX IF NOT EXISTS idx_application_beneficiary_created
    ON grant_application(beneficiary_id, created_at DESC);

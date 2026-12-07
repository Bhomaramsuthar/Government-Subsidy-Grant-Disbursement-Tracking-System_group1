-- Store only a keyed fingerprint for duplicate checks. Never persist the raw Aadhaar number.
ALTER TABLE beneficiaries ADD COLUMN IF NOT EXISTS aadhaar_fingerprint VARCHAR(64);
CREATE UNIQUE INDEX IF NOT EXISTS uq_beneficiaries_aadhaar_fingerprint
    ON beneficiaries(aadhaar_fingerprint) WHERE aadhaar_fingerprint IS NOT NULL;

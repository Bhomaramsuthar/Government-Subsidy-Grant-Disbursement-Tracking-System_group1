ALTER TABLE user_accounts ADD COLUMN IF NOT EXISTS invitation_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE officer_profiles ADD COLUMN IF NOT EXISTS effective_until DATE;
CREATE TABLE IF NOT EXISTS jurisdiction_nodes (
    id UUID PRIMARY KEY,
    district_id UUID NOT NULL REFERENCES analytics_jurisdictions(id),
    parent_id UUID,
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('SUB_DISTRICT','BLOCK','LOCAL_BODY','CITY','VILLAGE','WARD')),
    code VARCHAR(32) NOT NULL,
    name VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (id,district_id),
    FOREIGN KEY (parent_id,district_id) REFERENCES jurisdiction_nodes(id,district_id)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_locality_code
    ON jurisdiction_nodes (district_id,parent_id,lower(code)) NULLS NOT DISTINCT;
CREATE UNIQUE INDEX IF NOT EXISTS uk_locality_name
    ON jurisdiction_nodes (district_id,parent_id,lower(name)) NULLS NOT DISTINCT;
CREATE TABLE IF NOT EXISTS officer_jurisdictions (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES user_accounts(id),
    district_id UUID NOT NULL REFERENCES analytics_jurisdictions(id),
    locality_id UUID,
    role VARCHAR(40) NOT NULL,
    assigned_by UUID NOT NULL REFERENCES user_accounts(id),
    reason VARCHAR(500) NOT NULL,
    effective_from DATE NOT NULL,
    effective_until DATE,
    created_at TIMESTAMP NOT NULL,
    primary_assignment BOOLEAN NOT NULL DEFAULT FALSE,
    superseded_at TIMESTAMP,
    CHECK(effective_until IS NULL OR effective_until>=effective_from),
    FOREIGN KEY (locality_id,district_id) REFERENCES jurisdiction_nodes(id,district_id)
);
ALTER TABLE grant_application ADD COLUMN IF NOT EXISTS jurisdiction_locality_id UUID REFERENCES jurisdiction_nodes(id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_officer_current_primary ON officer_jurisdictions(account_id) WHERE primary_assignment AND superseded_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_officer_jurisdiction_period ON officer_jurisdictions(account_id,district_id,role,effective_from,effective_until);
CREATE INDEX IF NOT EXISTS idx_officer_jurisdiction_directory ON officer_jurisdictions(district_id,locality_id,effective_until);
ALTER TABLE jurisdiction_nodes ENABLE ROW LEVEL SECURITY;
ALTER TABLE officer_jurisdictions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON jurisdiction_nodes, officer_jurisdictions FROM PUBLIC;
DO $$
DECLARE api_role TEXT;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon','authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=api_role) THEN
            EXECUTE format('REVOKE ALL ON jurisdiction_nodes, officer_jurisdictions FROM %I',api_role);
        END IF;
    END LOOP;
END $$;

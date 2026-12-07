-- Optional demo-only schemes and beneficiary rows. Run only in a non-production database.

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

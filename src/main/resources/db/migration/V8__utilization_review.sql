ALTER TABLE IF EXISTS fund_utilizations
    ADD COLUMN IF NOT EXISTS evidence_document_id UUID REFERENCES application_documents(id),
    ADD COLUMN IF NOT EXISTS reviewed_by VARCHAR(255),
    ADD COLUMN IF NOT EXISTS reviewed_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS review_reason VARCHAR(1000);

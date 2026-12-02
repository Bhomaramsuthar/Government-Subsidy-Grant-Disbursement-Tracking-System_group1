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

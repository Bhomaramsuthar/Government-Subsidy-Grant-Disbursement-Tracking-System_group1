-- Monetary records remain in place. Summaries are reconstructed from the original jobs.
ALTER TABLE disbursement_plans ADD COLUMN IF NOT EXISTS activated_at timestamp;
ALTER TABLE disbursement_plans ADD COLUMN IF NOT EXISTS completed_at timestamp;
CREATE UNIQUE INDEX IF NOT EXISTS uq_open_plan_per_application ON disbursement_plans(application_id)
    WHERE plan_status IN ('DRAFT','ACTIVE');
ALTER TABLE payment_jobs ADD COLUMN IF NOT EXISTS updated_at timestamp;
CREATE UNIQUE INDEX IF NOT EXISTS uq_internal_transaction_reference ON payment_jobs(transaction_reference)
    WHERE transaction_reference IS NOT NULL;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS created_by varchar(255);
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS transaction_count integer;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS successful_transactions integer NOT NULL DEFAULT 0;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS failed_transactions integer NOT NULL DEFAULT 0;
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS successful_amount numeric(19,2);
ALTER TABLE payment_batches ADD COLUMN IF NOT EXISTS failed_amount numeric(19,2);
UPDATE payment_batches b SET transaction_count=t.n, successful_transactions=t.ok, failed_transactions=t.failed,
    successful_amount=t.paid, failed_amount=t.unpaid
FROM (SELECT batch_id, count(*) n, count(*) FILTER (WHERE status='SUCCESS') ok,
             count(*) FILTER (WHERE status='FAILED') failed,
             coalesce(sum(amount) FILTER (WHERE status='SUCCESS'),0) paid,
             coalesce(sum(amount) FILTER (WHERE status='FAILED'),0) unpaid FROM payment_jobs GROUP BY batch_id) t
WHERE b.id=t.batch_id AND b.transaction_count IS NULL;
-- Older Hibernate-generated PostgreSQL schemas may have a check enumerating the original batch states.
DO $$
DECLARE c record;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='payment_batches'::regclass AND contype='c'
            AND array_length(conkey,1)=1 AND pg_get_constraintdef(oid) LIKE '%PARTIALLY_PROCESSED%' LOOP
        EXECUTE format('ALTER TABLE payment_batches DROP CONSTRAINT %I',c.conname);
    END LOOP;
    ALTER TABLE payment_batches ADD CONSTRAINT ck_internal_batch_status CHECK
        (status IN ('DRAFT','VALIDATED','PROCESSING','PARTIALLY_PROCESSED','PARTIALLY_FAILED','COMPLETED','FAILED','CANCELLED'));
END $$;

-- Stage allocations and payment records are writable only via the server's authenticated workflow.
DO $$
DECLARE relation_name text; browser_role text;
BEGIN
    IF to_regclass('public.fund_utilizations') IS NOT NULL THEN
        CREATE UNIQUE INDEX IF NOT EXISTS uq_initial_stage_allocation ON fund_utilizations(disbursement_stage_id)
            WHERE category='STAGE_DISBURSEMENT';
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_utilization_amount' AND conrelid='fund_utilizations'::regclass) THEN
            ALTER TABLE fund_utilizations ADD CONSTRAINT ck_utilization_amount
                CHECK (amount_utilized >= 0 AND amount_utilized <= amount_disbursed);
        END IF;
    END IF;
    FOREACH relation_name IN ARRAY ARRAY['disbursement_plans','disbursement_stages','payment_jobs','payment_batches','fund_utilizations','supplementary_sanctions'] LOOP
        IF to_regclass('public.' || relation_name) IS NULL THEN CONTINUE; END IF;
        EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM PUBLIC', relation_name);
        FOREACH browser_role IN ARRAY ARRAY['anon','authenticated'] LOOP
            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=browser_role) THEN
                EXECUTE format('REVOKE ALL PRIVILEGES ON TABLE public.%I FROM %I', relation_name,browser_role);
            END IF;
        END LOOP;
    END LOOP;
END $$;

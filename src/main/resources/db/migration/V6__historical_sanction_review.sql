-- New tasks reconcile a source order while preserving the original, completed workflow.
ALTER TABLE verification_tasks ADD COLUMN IF NOT EXISTS historical_order_review boolean NOT NULL DEFAULT false;
CREATE UNIQUE INDEX IF NOT EXISTS uq_historical_order_task ON verification_tasks(application_id,stage) WHERE historical_order_review;
ALTER TABLE sanction_orders ADD COLUMN IF NOT EXISTS recorded_by varchar(255);
ALTER TABLE sanction_orders ADD COLUMN IF NOT EXISTS recorded_at timestamp;
ALTER TABLE sanction_orders ADD COLUMN IF NOT EXISTS existing_plan boolean NOT NULL DEFAULT false;
DO $$
DECLARE browser_role text;
BEGIN
    FOREACH browser_role IN ARRAY ARRAY['anon','authenticated'] LOOP
        IF EXISTS (SELECT FROM pg_roles WHERE rolname=browser_role) THEN
            EXECUTE format('REVOKE ALL PRIVILEGES ON public.sanction_orders FROM %I', browser_role);
        END IF;
    END LOOP;
END $$;
REVOKE ALL PRIVILEGES ON public.sanction_orders FROM PUBLIC;

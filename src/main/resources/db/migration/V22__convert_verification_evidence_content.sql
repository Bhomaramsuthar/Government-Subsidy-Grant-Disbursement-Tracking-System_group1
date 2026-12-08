-- Older Hibernate installations stored uploaded evidence as PostgreSQL large objects.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_attribute
        WHERE attrelid = 'verification_evidence'::regclass
          AND attname = 'content'
          AND atttypid = 'oid'::regtype
          AND NOT attisdropped
    ) THEN
        ALTER TABLE verification_evidence
            ALTER COLUMN content TYPE bytea USING pg_catalog.lo_get(content);
    END IF;
END $$;

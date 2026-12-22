-- UC-02/03: статусы и счётчики запуска импорта по контракту

-- 1) переименование счётчиков
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_name='transaction_sync_runs' AND column_name='records_fetched')
    THEN ALTER TABLE transaction_sync_runs RENAME COLUMN records_fetched TO records_received; END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_name='transaction_sync_runs' AND column_name='records_inserted')
    THEN ALTER TABLE transaction_sync_runs RENAME COLUMN records_inserted TO records_added; END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_name='transaction_sync_runs' AND column_name='records_invalid')
    THEN ALTER TABLE transaction_sync_runs RENAME COLUMN records_invalid TO records_rejected; END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_name='transaction_sync_runs' AND column_name='records_failed')
    THEN ALTER TABLE transaction_sync_runs RENAME COLUMN records_failed TO records_unprocessed; END IF;
END $$;

-- 2) dropped records_updated если есть
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_name='transaction_sync_runs' AND column_name='records_updated')
    THEN ALTER TABLE transaction_sync_runs DROP COLUMN records_updated; END IF;
END $$;

-- 3) records_skipped = unchanged + changed_duplicates
ALTER TABLE transaction_sync_runs ADD COLUMN IF NOT EXISTS records_skipped INTEGER NOT NULL DEFAULT 0;
UPDATE transaction_sync_runs
SET records_skipped = COALESCE(records_unchanged,0) + COALESCE(records_changed_duplicates,0)
WHERE records_skipped = 0;
ALTER TABLE transaction_sync_runs DROP COLUMN IF EXISTS records_unchanged;

-- 4) статусы
UPDATE transaction_sync_runs SET sync_status = 'COMPLETE' WHERE sync_status = 'SUCCESS';
UPDATE transaction_sync_runs SET sync_status = 'PARTIAL'  WHERE sync_status = 'PARTIAL_SUCCESS';

-- 5) check статуса
DO $$
DECLARE r RECORD;
BEGIN
    FOR r IN SELECT conname FROM pg_constraint
             WHERE conrelid = 'transaction_sync_runs'::regclass
               AND contype = 'c'
               AND pg_get_constraintdef(oid) LIKE '%sync_status%'
    LOOP
        EXECUTE 'ALTER TABLE transaction_sync_runs DROP CONSTRAINT ' || quote_ident(r.conname);
    END LOOP;
END $$;
ALTER TABLE transaction_sync_runs ADD CONSTRAINT transaction_sync_runs_sync_status_check
    CHECK (sync_status IN ('RUNNING', 'COMPLETE', 'PARTIAL', 'FAILED'));

-- 6) инварианты контракта
ALTER TABLE transaction_sync_runs DROP CONSTRAINT IF EXISTS chk_sync_runs_changed_dup_within_skipped;
ALTER TABLE transaction_sync_runs DROP CONSTRAINT IF EXISTS chk_sync_runs_classif_within_added;

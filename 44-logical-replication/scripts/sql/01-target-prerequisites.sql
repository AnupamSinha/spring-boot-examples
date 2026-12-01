-- Run on the TARGET. Read-only checks.
SELECT current_setting('server_version') AS server_version;

-- Worker limits: one apply worker per subscription plus up to max_sync_workers_per_subscription
-- table-sync workers, all drawn from max_logical_replication_workers (itself drawn from max_worker_processes).
SELECT name, setting
FROM pg_settings
WHERE name IN ('max_logical_replication_workers', 'max_sync_workers_per_subscription', 'max_worker_processes',
               'max_replication_slots')
ORDER BY name;

-- The target must already contain every published table (DDL is not replicated).
SELECT schemaname, tablename FROM pg_tables WHERE schemaname = 'public' ORDER BY 1, 2;

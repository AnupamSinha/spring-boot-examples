-- Run on the TARGET. Per-table state of the initial copy.
-- i = initialize, d = data is being copied, f = finished table copy, s = synchronized, r = ready (normal replication)
SELECT s.subname,
       sr.srrelid::regclass AS table_name,
       sr.srsubstate        AS state_code,
       CASE sr.srsubstate
           WHEN 'i' THEN 'initialize'
           WHEN 'd' THEN 'data is being copied'
           WHEN 'f' THEN 'finished table copy'
           WHEN 's' THEN 'synchronized'
           WHEN 'r' THEN 'ready (normal replication)'
       END                  AS state,
       sr.srsublsn
FROM pg_subscription_rel sr
JOIN pg_subscription s ON s.oid = sr.srsubid
WHERE s.subname = 'sub_migrate'
ORDER BY sr.srrelid::regclass::text;

-- Errors raised by the apply and table-sync workers (PostgreSQL 15 and later).
SELECT subname, apply_error_count, sync_error_count
FROM pg_stat_subscription_stats
WHERE subname = 'sub_migrate';

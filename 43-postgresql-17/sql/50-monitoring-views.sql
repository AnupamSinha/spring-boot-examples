-- PostgreSQL 17 monitoring views. All are plain SELECTs and are safe to run on any 17 server.

-- Checkpointer statistics, split out of pg_stat_bgwriter in 17.
SELECT num_timed, num_requested, buffers_written, write_time, sync_time, stats_reset
FROM pg_stat_checkpointer;

-- Wait event descriptions (new view in 17). Columns are type, name, description.
SELECT type, name, description
FROM pg_wait_events
WHERE name = 'ClientRead';

-- Vacuum progress: renamed and new columns in 17.
SELECT relid::regclass AS table_name, phase,
       heap_blks_total, heap_blks_scanned,
       indexes_total, indexes_processed,
       dead_tuple_bytes, max_dead_tuple_bytes, num_dead_item_ids
FROM pg_stat_progress_vacuum;

-- Logical replication subscriber monitoring (worker_type is new in 17).
SELECT subname, worker_type, pid FROM pg_stat_subscription;
SELECT subname, apply_error_count, sync_error_count, stats_reset FROM pg_stat_subscription_stats;

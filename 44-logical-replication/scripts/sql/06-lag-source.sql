-- Run on the SOURCE. Slot health and WAL retention. Only columns available on PostgreSQL 13 to 17 are used.
-- active           : a subscriber is connected and streaming this slot
-- retained_wal     : WAL the slot forces the server to keep (current LSN minus restart_lsn)
-- unconfirmed_bytes: WAL after the position the subscriber last confirmed. Not always 0 on an idle
--                    system, because the server also writes WAL that is not part of any publication.
-- wal_status       : reserved / extended / unreserved / lost. 'lost' means the slot can no longer be used
--                    and the subscription must be rebuilt. Only meaningful with max_slot_wal_keep_size set.
SELECT s.slot_name,
       s.active,
       s.wal_status,
       s.safe_wal_size,
       pg_size_pretty(pg_wal_lsn_diff(pg_current_wal_lsn(), s.restart_lsn)) AS retained_wal,
       pg_wal_lsn_diff(pg_current_wal_lsn(), s.confirmed_flush_lsn)         AS unconfirmed_bytes
FROM pg_replication_slots s
WHERE s.slot_type = 'logical'
ORDER BY s.slot_name;

-- Walsender view. For logical replication the lag columns are NULL when the output plugin sends no
-- tracking messages and after a short idle period, so treat NULL as "unknown", not as zero.
SELECT application_name, state, sent_lsn, write_lsn, flush_lsn, replay_lsn,
       write_lag, flush_lag, replay_lag
FROM pg_stat_replication
ORDER BY application_name;

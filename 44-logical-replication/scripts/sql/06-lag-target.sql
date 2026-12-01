-- Run on the TARGET. Subscription workers: one row per apply worker and per running table-sync worker.
-- received_lsn   : last WAL position received from the source
-- latest_end_lsn : last position the worker reported back to the source
-- latest_end_time: when that report was made
SELECT subname, pid, relid::regclass AS syncing_table, received_lsn, latest_end_lsn,
       last_msg_send_time, last_msg_receipt_time, latest_end_time
FROM pg_stat_subscription
ORDER BY subname, relid NULLS FIRST;

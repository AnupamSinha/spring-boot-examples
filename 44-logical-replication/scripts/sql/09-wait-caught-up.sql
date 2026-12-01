-- Run on the PUBLISHER with psql -v slot=sub_migrate_slot -v target_lsn=0/16B3748.
-- Returns true once the subscriber has confirmed everything up to the LSN captured after writes stopped.
SELECT coalesce(confirmed_flush_lsn >= :'target_lsn'::pg_lsn, false) AS caught_up
FROM pg_replication_slots
WHERE slot_name = :'slot';

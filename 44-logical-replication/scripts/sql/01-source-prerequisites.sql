-- Run on the SOURCE. Read-only checks.

-- 1. Server settings logical replication depends on. wal_level needs a restart to change.
SELECT name, setting
FROM pg_settings
WHERE name IN ('wal_level', 'max_wal_senders', 'max_replication_slots', 'max_slot_wal_keep_size')
ORDER BY name;

-- 2. Tables that would make UPDATE/DELETE fail on the SOURCE once published: no primary key and
--    default replica identity, or replica identity NOTHING. Fix with a primary key, a unique index
--    + ALTER TABLE ... REPLICA IDENTITY USING INDEX, or (last resort) REPLICA IDENTITY FULL.
SELECT c.oid::regclass AS table_without_usable_replica_identity
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE c.relkind IN ('r', 'p')
  AND n.nspname NOT IN ('pg_catalog', 'information_schema')
  AND n.nspname !~ '^pg_toast'
  AND (
        (c.relreplident = 'd'
         AND NOT EXISTS (SELECT 1 FROM pg_index i WHERE i.indrelid = c.oid AND i.indisprimary))
        OR c.relreplident = 'n'
      )
ORDER BY 1;

-- 3. Tables that cannot be published at all (unlogged or temporary).
SELECT c.oid::regclass AS table_that_cannot_be_published, c.relpersistence
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE c.relkind IN ('r', 'p')
  AND c.relpersistence <> 'p'
  AND n.nspname NOT IN ('pg_catalog', 'information_schema')
  AND n.nspname !~ '^pg_temp'
ORDER BY 1;

-- 4. Large objects are not replicated. Anything above zero needs a separate plan.
SELECT count(*) AS large_objects FROM pg_largeobject_metadata;

-- 5. Sequences that will need catch-up at cutover (sequence data is not replicated).
SELECT schemaname, sequencename, last_value FROM pg_sequences ORDER BY 1, 2;

-- 6. Roles that may connect for replication.
SELECT rolname, rolreplication, rolsuper FROM pg_roles WHERE rolreplication ORDER BY 1;

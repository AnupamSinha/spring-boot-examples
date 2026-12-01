-- PostgreSQL 17: logical replication failover slots. NOT runnable on a single server: it needs a
-- publisher, a physical standby and a subscriber. Shown for reference only, never executed here.

-- Publisher (primary):
--   postgresql.conf: wal_level = logical
--   synchronized_standby_slots = 'standby_physical_slot'   -- optional, keeps logical decoding behind the standby
CREATE PUBLICATION app_pub FOR TABLE product_inventory;

-- Subscriber: failover = true marks the slot on the publisher for synchronization to standbys.
CREATE SUBSCRIPTION app_sub
    CONNECTION 'host=primary.example.com dbname=pg17 user=repl'
    PUBLICATION app_pub
    WITH (failover = true);

-- An existing subscription can be changed (not inside a transaction block):
-- ALTER SUBSCRIPTION app_sub SET (failover = true);

-- Alternative for non-PostgreSQL consumers: fifth argument of pg_create_logical_replication_slot().
-- SELECT pg_create_logical_replication_slot('my_slot', 'pgoutput', false, false, true);

-- Standby (postgresql.conf):
--   sync_replication_slots = on
--   hot_standby_feedback = on
--   primary_slot_name = 'standby_physical_slot'
--   primary_conninfo must contain a valid dbname for slot synchronization

-- On the primary: slots marked for failover.
SELECT slot_name, failover FROM pg_replication_slots WHERE failover AND NOT temporary;

-- On the standby: is the slot synchronized and usable after promotion?
SELECT slot_name, (synced AND NOT temporary AND invalidation_reason IS NULL) AS failover_ready
FROM pg_replication_slots;

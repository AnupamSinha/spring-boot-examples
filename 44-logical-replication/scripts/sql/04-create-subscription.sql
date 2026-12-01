-- Run on the TARGET with psql, passing the connection string as a variable, for example:
--   psql -v conninfo="host=source port=5432 dbname=appdb user=replicator password=..." -f 04-create-subscription.sql
-- This must be a single statement outside a transaction block, because it creates the slot on the source.
-- The CONNECTION host is resolved by the TARGET server, not by the machine running psql.
CREATE SUBSCRIPTION sub_migrate
    CONNECTION :'conninfo'
    PUBLICATION pub_migrate
    WITH (copy_data = true, create_slot = true, slot_name = 'sub_migrate_slot',
          enabled = true, synchronous_commit = 'off');

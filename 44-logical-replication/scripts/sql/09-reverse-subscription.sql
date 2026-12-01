-- Run on the SOURCE (the old primary) with psql -v conninfo="host=target port=5432 dbname=appdb user=replicator password=...".
-- copy_data = false: the tables already hold identical data. The slot is created on the target NOW, so every
-- change made on the target from this moment on is retained for the old database. Create this before the
-- application is allowed to write to the target; anything written earlier would never be sent back.
-- Only valid after the forward subscription has been dropped, otherwise the two directions replicate in a loop.
CREATE SUBSCRIPTION sub_rollback
    CONNECTION :'conninfo'
    PUBLICATION pub_rollback
    WITH (copy_data = false, create_slot = true, slot_name = 'sub_rollback_slot',
          enabled = true, synchronous_commit = 'off');

-- Run on the TARGET after catch-up and verification. DISABLE first so the apply worker is stopped, then DROP,
-- which also drops the slot on the source (the source must be reachable for that; otherwise run
-- ALTER SUBSCRIPTION sub_migrate SET (slot_name = NONE) before DROP and clean the slot up by hand).
-- DROP SUBSCRIPTION cannot run inside a transaction block while it owns a remote slot.
ALTER SUBSCRIPTION sub_migrate DISABLE;
DROP SUBSCRIPTION sub_migrate;

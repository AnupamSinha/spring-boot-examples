-- Cleanup of publications that are no longer needed. IF EXISTS keeps the step re-runnable; run the file on
-- both databases (pub_migrate exists on the source, pub_rollback on the target).
DROP PUBLICATION IF EXISTS pub_migrate;
DROP PUBLICATION IF EXISTS pub_rollback;

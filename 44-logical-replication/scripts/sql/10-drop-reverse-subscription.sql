-- Run on the SOURCE (old primary) when the rollback is complete or the old database is being retired.
ALTER SUBSCRIPTION sub_rollback DISABLE;
DROP SUBSCRIPTION sub_rollback;

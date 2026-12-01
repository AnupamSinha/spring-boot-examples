-- Run on the DEPARTING database with psql -v app_role=app_user. Stops application writes at the database
-- level. REVOKE is checked per statement, so statements issued after it fail. Sessions of the role are then
-- terminated so no transaction that already wrote can still commit after the catch-up LSN is captured.
-- Reads keep working. Superusers and the replication workers are not affected.
REVOKE INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public FROM :"app_role";

SELECT count(pg_terminate_backend(pid)) AS terminated_sessions
FROM pg_stat_activity
WHERE datname = current_database()
  AND usename = :'app_role'
  AND pid <> pg_backend_pid();

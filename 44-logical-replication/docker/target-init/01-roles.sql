-- Roles only: the target has no tables yet. The default privileges make the tables created later by
-- scripts/02-create-target-schema.sh (run as the same admin role) readable and writable by the same roles.
-- Lab-only passwords.
CREATE ROLE replicator WITH LOGIN REPLICATION PASSWORD 'replicator_secret';
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO replicator;

CREATE ROLE app_user WITH LOGIN PASSWORD 'app_secret';
GRANT pg_monitor TO app_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO app_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO app_user;

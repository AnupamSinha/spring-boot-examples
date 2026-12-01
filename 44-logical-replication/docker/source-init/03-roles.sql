-- Lab-only passwords. Use a secret store and TLS for anything real.

-- Role the subscriber connects with: REPLICATION attribute plus SELECT for the initial table copy.
CREATE ROLE replicator WITH LOGIN REPLICATION PASSWORD 'replicator_secret';
GRANT SELECT ON ALL TABLES IN SCHEMA public TO replicator;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO replicator;

-- Role the Spring Boot app connects with. pg_monitor lets it read other sessions' columns in
-- pg_stat_replication (lag report); it is not needed for the data path.
CREATE ROLE app_user WITH LOGIN PASSWORD 'app_secret';
GRANT pg_monitor TO app_user;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO app_user;
GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO app_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO app_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO app_user;

-- PostgreSQL 17: MAINTAIN privilege and pg_maintain predefined role.
-- Allows VACUUM, ANALYZE, REINDEX, REFRESH MATERIALIZED VIEW, CLUSTER and LOCK TABLE.
-- Requires 00-schema.sql and a role that may create roles.

CREATE ROLE ops_role NOLOGIN;
GRANT MAINTAIN ON product_inventory TO ops_role;

CREATE ROLE ops_user LOGIN;
GRANT pg_maintain TO ops_user;

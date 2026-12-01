-- Run on a database whose writes were blocked by 09-block-writes.sql, with psql -v app_role=app_user.
GRANT INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO :"app_role";

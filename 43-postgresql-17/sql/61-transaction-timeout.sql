-- PostgreSQL 17: transaction_timeout ends sessions whose transaction runs longer than the limit.
-- The PostgreSQL docs advise against setting it in postgresql.conf because it would affect all
-- sessions. Set it per role or per database instead. Run after 60-maintain-privilege.sql.

ALTER ROLE ops_user SET transaction_timeout = '5min';

SHOW transaction_timeout;

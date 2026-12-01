-- PostgreSQL 17: COPY ... ON_ERROR ignore and LOG_VERBOSITY verbose.
-- psql-only script (inline data after FROM STDIN, ended by \.). Requires 00-schema.sql.
--
-- ON_ERROR ignore skips rows whose field text cannot be converted to the column type
-- (here: 'abc' in a bigint column). It does not skip constraint violations such as a duplicate
-- primary key, and it does not skip rows with the wrong number of columns; those still abort the COPY.
-- The skipped-row count and, with LOG_VERBOSITY verbose, one line per skipped row are sent as NOTICE messages.

COPY import_orders (order_id, customer_id, total, status)
FROM STDIN
WITH (FORMAT csv, HEADER true, ON_ERROR ignore, LOG_VERBOSITY verbose);
order_id,customer_id,total,status
1,10,19.99,NEW
2,abc,5.00,NEW
3,30,7.50,PAID
\.

SELECT order_id, customer_id, total, status FROM import_orders ORDER BY order_id;

-- While a long COPY runs, from another session:
SELECT relid::regclass AS table_name, tuples_processed, tuples_excluded, tuples_skipped
FROM pg_stat_progress_copy;

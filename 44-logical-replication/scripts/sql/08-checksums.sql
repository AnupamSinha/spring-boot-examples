-- Run on BOTH databases (psql -q -At) and diff the output. Per table: row count and an order-independent
-- checksum = sum over rows of the first 64 bits of md5(row text). The row text depends on column ORDER and
-- on these session settings, so they are pinned. Only valid when writes to both databases are stopped.
SET TimeZone = 'UTC';
SET DateStyle = 'ISO, MDY';
SET IntervalStyle = 'postgres';
SET bytea_output = 'hex';
SET extra_float_digits = 1;

SELECT tablename,
       (xpath('/row/n/text()', x))[1]::text AS row_count,
       (xpath('/row/h/text()', x))[1]::text AS checksum
FROM (
    SELECT tablename,
           query_to_xml(
               format($q$SELECT count(*) AS n,
                                coalesce(sum(('x' || substr(md5(t::text), 1, 16))::bit(64)::bigint::numeric), 0) AS h
                         FROM %I.%I AS t$q$, schemaname, tablename),
               false, true, '') AS x
    FROM pg_tables
    WHERE schemaname = 'public'
) AS per_table
ORDER BY tablename;

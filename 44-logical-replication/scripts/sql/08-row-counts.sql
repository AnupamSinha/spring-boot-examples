-- Run on BOTH databases (psql -q -At) and diff the output. Counts rows of every table in schema public,
-- discovered from the catalog so the list cannot drift from the schema.
SELECT tablename,
       (xpath('/row/n/text()',
              query_to_xml(format('SELECT count(*) AS n FROM %I.%I', schemaname, tablename), false, true, '')))[1]::text AS row_count
FROM pg_tables
WHERE schemaname = 'public'
ORDER BY tablename;

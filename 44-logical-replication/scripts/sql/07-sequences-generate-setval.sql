-- Run on the DEPARTING database (the source at cutover) with psql -At -v margin=1000. Prints one
-- "SELECT setval(...)" statement per sequence that has been used; apply the output on the ENTERING database.
-- Run it only after writes to the departing database have stopped, otherwise the values are stale.
-- last_value can be ahead of the last value handed out (sequence caching), which is safe. The margin
-- leaves room above the last value, and LEAST keeps the result inside the sequence's own maximum.
SELECT format('SELECT setval(%L, %s, true);',
              quote_ident(schemaname) || '.' || quote_ident(sequencename),
              LEAST(last_value + :margin, max_value))
FROM pg_sequences
WHERE last_value IS NOT NULL
  AND schemaname NOT IN ('pg_catalog', 'information_schema')
ORDER BY schemaname, sequencename;

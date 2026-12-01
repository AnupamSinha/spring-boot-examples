-- PostgreSQL 17: ON EMPTY / ON ERROR clauses on JSON_TABLE columns.
-- A missing path yields NULL unless DEFAULT ... ON EMPTY is given.
-- Requires 00-schema.sql.

INSERT INTO app_events (payload) VALUES ('{"event": "order_placed"}');

SELECT e.id AS event_id, jt.*
FROM app_events e,
     JSON_TABLE(
         e.payload,
         '$' COLUMNS (
             event  text PATH '$.event',
             coupon text PATH '$.coupon' DEFAULT 'NONE' ON EMPTY
         )
     ) AS jt
ORDER BY e.id;

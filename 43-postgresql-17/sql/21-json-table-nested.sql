-- PostgreSQL 17: NESTED PATH inside JSON_TABLE keeps parent columns next to each array element.
-- Requires 00-schema.sql.

INSERT INTO app_events (payload) VALUES
('{"event": "order_placed",
   "items": [{"sku": "A100", "qty": 2}, {"sku": "B200", "qty": 1}]}');

SELECT e.id AS event_id, jt.event, jt.sku, jt.qty
FROM app_events e,
     JSON_TABLE(
         e.payload,
         '$' COLUMNS (
             event text PATH '$.event',
             NESTED PATH '$.items[*]' COLUMNS (
                 sku text PATH '$.sku',
                 qty int  PATH '$.qty'
             )
         )
     ) AS jt
ORDER BY e.id, jt.sku;

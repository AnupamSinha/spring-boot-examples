-- PostgreSQL 17: JSON_TABLE() turns a JSON document into rows.
-- Requires 00-schema.sql.

INSERT INTO app_events (payload) VALUES
('{"event": "order_placed",
   "customer": {"id": 8821, "tier": "gold", "country": "SG"},
   "items": [{"sku": "A100", "qty": 2, "price": 49.99},
             {"sku": "B200", "qty": 1, "price": 12.50}],
   "payment": {"method": "card", "status": "captured"}}');

-- One row per event, top-level fields as typed columns.
SELECT e.id AS event_id, jt.*
FROM app_events e,
     JSON_TABLE(
         e.payload,
         '$' COLUMNS (
             event      text   PATH '$.event',
             cust_id    bigint PATH '$.customer.id',
             tier       text   PATH '$.customer.tier',
             country    text   PATH '$.customer.country',
             pay_method text   PATH '$.payment.method',
             pay_status text   PATH '$.payment.status'
         )
     ) AS jt
ORDER BY e.id;

-- One row per array element.
SELECT e.id AS event_id,
       jt.line_no,
       jt.sku,
       jt.qty,
       jt.price,
       jt.qty * jt.price AS line_total
FROM app_events e,
     JSON_TABLE(
         e.payload,
         '$.items[*]' COLUMNS (
             line_no FOR ORDINALITY,
             sku     text    PATH '$.sku',
             qty     int     PATH '$.qty',
             price   numeric PATH '$.price'
         )
     ) AS jt
WHERE e.payload ->> 'event' = 'order_placed'
ORDER BY e.id, jt.line_no;

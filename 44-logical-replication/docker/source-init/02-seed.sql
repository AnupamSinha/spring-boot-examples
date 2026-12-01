-- Small deterministic data set (no random values), so row counts and checksums are reproducible.
INSERT INTO users (email)
SELECT 'user' || g || '@example.com' FROM generate_series(1, 1000) AS g;

INSERT INTO products (sku, name, price_cents)
SELECT 'SKU-' || g, 'Product ' || g, 100 + g * 5 FROM generate_series(1, 50) AS g;

INSERT INTO orders (user_id, status, total_cents)
SELECT 1 + (g % 1000), (ARRAY['NEW', 'PAID', 'SHIPPED'])[1 + (g % 3)], 0
FROM generate_series(1, 3000) AS g;

INSERT INTO order_items (order_id, product_id, quantity, price_cents)
SELECT 1 + (g % 3000), 1 + (g % 50), 1 + (g % 4), 100 + (g % 50) * 5
FROM generate_series(1, 9000) AS g;

UPDATE orders o
SET total_cents = s.total
FROM (SELECT order_id, sum(quantity * price_cents) AS total FROM order_items GROUP BY order_id) AS s
WHERE s.order_id = o.id;

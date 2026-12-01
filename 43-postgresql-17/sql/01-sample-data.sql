-- Sample rows for the demo. Mounted by docker-compose.yml after 00-schema.sql.

INSERT INTO product_inventory (sku, name, quantity) VALUES
    ('SKU-100', 'Widget A', 20),
    ('SKU-400', 'Widget D', 5);

INSERT INTO app_events (payload) VALUES
('{"event": "order_placed",
   "customer": {"id": 8821, "tier": "gold", "country": "SG"},
   "items": [{"sku": "A100", "qty": 2, "price": 49.99},
             {"sku": "B200", "qty": 1, "price": 12.50}],
   "payment": {"method": "card", "status": "captured"}}'),
('{"event": "order_placed",
   "customer": {"id": 4410, "tier": "free", "country": "US"},
   "items": [{"sku": "C300", "qty": 3, "price": 8.00}],
   "payment": {"method": "paypal", "status": "pending"},
   "coupon": "WELCOME10"}');

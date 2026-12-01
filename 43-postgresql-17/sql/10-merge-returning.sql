-- PostgreSQL 17: MERGE ... RETURNING with merge_action().
-- MERGE itself exists since PostgreSQL 15; RETURNING and merge_action() are new in 17.
-- Requires 00-schema.sql. Run in one session (the source table is a temp table).

CREATE TEMP TABLE incoming_shipment (
    sku      TEXT PRIMARY KEY,
    name     TEXT,
    quantity INT NOT NULL
);

INSERT INTO incoming_shipment VALUES
    ('SKU-100', 'Widget A', 50),
    ('SKU-200', 'Widget B', 30),
    ('SKU-300', 'Widget C', 10);

INSERT INTO product_inventory (sku, name, quantity) VALUES
    ('SKU-100', 'Widget A', 20),
    ('SKU-400', 'Widget D', 5)
ON CONFLICT (sku) DO NOTHING;

-- Columns in RETURNING are qualified with target. because source has columns with the same names.
MERGE INTO product_inventory AS target
USING incoming_shipment AS source
ON target.sku = source.sku
WHEN MATCHED THEN
    UPDATE SET quantity   = target.quantity + source.quantity,
               name       = COALESCE(source.name, target.name),
               updated_at = now()
WHEN NOT MATCHED THEN
    INSERT (sku, name, quantity)
    VALUES (source.sku, COALESCE(source.name, source.sku), source.quantity)
RETURNING merge_action() AS action,
          target.sku,
          target.quantity,
          target.updated_at;

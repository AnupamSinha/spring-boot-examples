-- PostgreSQL 17: WHEN NOT MATCHED BY SOURCE.
-- WHEN NOT MATCHED [BY TARGET] fires for source rows that have no target row (INSERT).
-- WHEN NOT MATCHED BY SOURCE fires for target rows that have no source row.
-- Requires 00-schema.sql. Run in one session.

CREATE TEMP TABLE shipment_snapshot (
    sku      TEXT PRIMARY KEY,
    name     TEXT NOT NULL,
    quantity INT NOT NULL
);

INSERT INTO shipment_snapshot VALUES ('SKU-100', 'Widget A', 10);

INSERT INTO product_inventory (sku, name, quantity) VALUES
    ('SKU-100', 'Widget A', 1),
    ('SKU-EMPTY', 'Sold out item', 0),
    ('SKU-STOCKED', 'Item with stock', 7)
ON CONFLICT (sku) DO NOTHING;

-- SKU-EMPTY is not in the snapshot and has quantity 0, so it is deleted.
-- SKU-STOCKED is not in the snapshot but has stock, so no WHEN clause applies and it is left alone.
MERGE INTO product_inventory AS target
USING shipment_snapshot AS source
ON target.sku = source.sku
WHEN MATCHED THEN
    UPDATE SET quantity = target.quantity + source.quantity,
               updated_at = now()
WHEN NOT MATCHED THEN
    INSERT (sku, name, quantity)
    VALUES (source.sku, source.name, source.quantity)
WHEN NOT MATCHED BY SOURCE AND target.quantity = 0 THEN
    DELETE
RETURNING merge_action() AS action, target.sku, target.quantity;

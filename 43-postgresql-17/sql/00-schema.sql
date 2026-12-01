-- Schema used by the Spring Boot application and by the integration test.
-- Mounted by docker-compose.yml into /docker-entrypoint-initdb.d.

CREATE TABLE product_inventory (
    sku         TEXT PRIMARY KEY,
    name        TEXT NOT NULL,
    quantity    INT NOT NULL DEFAULT 0 CHECK (quantity >= 0),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE app_events (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    payload     JSONB NOT NULL
);

CREATE TABLE import_orders (
    order_id    BIGINT PRIMARY KEY,
    customer_id BIGINT,
    total       NUMERIC(12, 2),
    status      TEXT
);

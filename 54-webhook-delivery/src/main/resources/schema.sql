CREATE TABLE IF NOT EXISTS orders (
    id          BIGSERIAL PRIMARY KEY,
    status      TEXT NOT NULL,
    total_cents BIGINT NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS webhook_subscriptions (
    id                          BIGSERIAL PRIMARY KEY,
    event_type                  TEXT NOT NULL,
    target_url                  TEXT NOT NULL,
    secret                      TEXT NOT NULL,
    previous_secret             TEXT,
    previous_secret_expires_at  TIMESTAMPTZ,
    api_version                 TEXT NOT NULL DEFAULT '2024-01',
    rate_limit_per_sec          INT NOT NULL DEFAULT 10,
    active                      BOOLEAN NOT NULL DEFAULT TRUE,
    consecutive_failures        INT NOT NULL DEFAULT 0,
    circuit_open_until          TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_subscriptions_event ON webhook_subscriptions (event_type) WHERE active;

CREATE TABLE IF NOT EXISTS outbox_events (
    id            BIGSERIAL PRIMARY KEY,
    event_id      UUID NOT NULL UNIQUE,
    event_type    TEXT NOT NULL,
    aggregate_id  TEXT NOT NULL,
    payload       JSONB NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    fanned_out_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_outbox_unfanned ON outbox_events (id) WHERE fanned_out_at IS NULL;

CREATE TABLE IF NOT EXISTS webhook_deliveries (
    id                  BIGSERIAL PRIMARY KEY,
    event_id            UUID NOT NULL,
    subscription_id     BIGINT NOT NULL REFERENCES webhook_subscriptions(id),
    event_type          TEXT NOT NULL,
    aggregate_id        TEXT NOT NULL,
    payload             JSONB NOT NULL,
    status              TEXT NOT NULL DEFAULT 'PENDING',
    attempt_count       INT NOT NULL DEFAULT 0,
    max_attempts        INT NOT NULL DEFAULT 8,
    next_attempt_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    lease_expires_at    TIMESTAMPTZ,
    last_response_code  INT,
    last_error          TEXT,
    delivered_at        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (event_id, subscription_id)
);
CREATE INDEX IF NOT EXISTS idx_webhook_pending ON webhook_deliveries (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_webhook_lease ON webhook_deliveries (lease_expires_at) WHERE status = 'IN_PROGRESS';
CREATE INDEX IF NOT EXISTS idx_webhook_dead_letter ON webhook_deliveries (subscription_id, created_at) WHERE status = 'DEAD_LETTER';

CREATE TABLE IF NOT EXISTS webhook_delivery_attempts (
    id               BIGSERIAL PRIMARY KEY,
    delivery_id      BIGINT NOT NULL REFERENCES webhook_deliveries(id) ON DELETE CASCADE,
    attempt_no       INT NOT NULL,
    started_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    duration_ms      INT NOT NULL,
    response_code    INT NOT NULL,
    error            TEXT,
    response_snippet TEXT
);
CREATE INDEX IF NOT EXISTS idx_attempts_delivery ON webhook_delivery_attempts (delivery_id, attempt_no);

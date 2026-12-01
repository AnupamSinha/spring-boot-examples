-- ClickHouse schema for the analytics example.
-- Applied statement by statement by SchemaInitializer (the JDBC v2 driver does not allow
-- multi-statement SQL). Every statement is idempotent. The target database comes from the
-- JDBC URL, so no CREATE DATABASE / USE statement appears here.

-- Raw events. Sorted by (event_type, day, user_id) so the common "one event type over a
-- time range" filter can use the sparse primary index. Partitioned by month: ClickHouse
-- documents partitioning as a data-management tool (TTL, DROP PARTITION), not a query
-- optimisation, and advises against keys finer than a month in most cases.
CREATE TABLE IF NOT EXISTS events
(
    event_id    UUID,
    event_type  LowCardinality(String),
    user_id     UInt64,
    session_id  String CODEC(ZSTD(3)),
    country     LowCardinality(String),
    device      LowCardinality(String),
    amount      Decimal(18, 2),
    duration_ms UInt32 CODEC(T64, ZSTD),
    event_time  DateTime('UTC') CODEC(Delta, ZSTD),
    created_at  DateTime('UTC') DEFAULT now(),

    INDEX idx_country country    TYPE set(100)         GRANULARITY 4,
    INDEX idx_session session_id TYPE bloom_filter(0.01) GRANULARITY 1,
    INDEX idx_amount  amount     TYPE minmax           GRANULARITY 4
)
ENGINE = MergeTree
PARTITION BY toYYYYMM(event_time)
ORDER BY (event_type, toDate(event_time), user_id)
TTL event_time + INTERVAL 180 DAY
SETTINGS index_granularity = 8192;

-- Pre-aggregation 1: additive measures only (count, revenue). SummingMergeTree adds the
-- numeric columns of rows with the same sorting key during background merges. Merges are
-- eventual, so queries must still use sum(...) ... GROUP BY.
CREATE TABLE IF NOT EXISTS events_daily_by_country
(
    day           Date,
    country       LowCardinality(String),
    event_count   UInt64,
    total_revenue Decimal(18, 2)
)
ENGINE = SummingMergeTree
PARTITION BY toYYYYMM(day)
ORDER BY (day, country);

CREATE MATERIALIZED VIEW IF NOT EXISTS events_daily_by_country_mv
TO events_daily_by_country
AS
SELECT
    toDate(event_time) AS day,
    country            AS country,
    count()            AS event_count,
    sum(amount)        AS total_revenue
FROM events
GROUP BY day, country;

-- Pre-aggregation 2: distinct users. A distinct count is NOT additive, so it cannot live in
-- a SummingMergeTree column. Store the aggregate state (uniqState) in an
-- AggregatingMergeTree table and read it back with uniqMerge.
CREATE TABLE IF NOT EXISTS events_daily_agg
(
    day          Date,
    country      LowCardinality(String),
    unique_users AggregateFunction(uniq, UInt64)
)
ENGINE = AggregatingMergeTree
PARTITION BY toYYYYMM(day)
ORDER BY (day, country);

CREATE MATERIALIZED VIEW IF NOT EXISTS events_daily_agg_mv
TO events_daily_agg
AS
SELECT
    toDate(event_time)  AS day,
    country             AS country,
    uniqState(user_id)  AS unique_users
FROM events
GROUP BY day, country;

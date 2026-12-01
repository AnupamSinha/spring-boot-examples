# Spring Boot ClickHouse Analytics

Event analytics on ClickHouse with Spring Boot. Events are accepted over HTTP, buffered in a bounded in-memory batch writer, and inserted into a MergeTree table in batches. Two materialized views maintain daily pre-aggregates, and a query API serves time-bucketed counts, top-N, rolling averages and percentiles using bind parameters and whitelisted identifiers.

## Features
- `events` MergeTree table: monthly partitions, sort key `(event_type, toDate(event_time), user_id)`, column codecs, skipping indexes, 180-day TTL
- Materialized view into a `SummingMergeTree` table for additive measures (event count, revenue)
- Materialized view into an `AggregatingMergeTree` table using `uniqState` (write) and `uniqMerge` (read) for distinct users
- Batching writer: flush when the buffer reaches the batch size or the oldest event has waited the flush interval
- Bounded buffer with a backpressure policy (`REJECT` returns 503, `BLOCK` waits up to a timeout)
- Failed batches stay in the buffer, are retried with exponential backoff, and are dead-lettered after a configured number of attempts
- Graceful shutdown: new events are refused, then the remaining batches are flushed
- Query API: columns, metrics and bucket sizes come from enums; values are `?` parameters; `days` and `limit` are range-checked
- Schema applied at startup from `clickhouse/schema.sql`, one idempotent statement at a time

## Tech Stack
| Component | Version |
|-----------|---------|
| Java | 21 |
| Spring Boot | 3.5.0 |
| ClickHouse server (docker-compose) | `clickhouse/clickhouse-server:25.8` |
| ClickHouse JDBC driver | `com.clickhouse:clickhouse-jdbc` 0.9.8 (`all` classifier), HTTP protocol |
| Tests | JUnit 5, Mockito, MockMvc, Testcontainers |

## Running
```bash
# Start ClickHouse
docker compose up -d

# Run the application (creates the tables and views at startup)
mvn spring-boot:run

# Tests (the Testcontainers test is skipped when Docker is unavailable)
mvn test
```

Try it:
```bash
curl -X POST localhost:8080/api/events -H 'Content-Type: application/json' \
  -d '{"eventType":"purchase","userId":42,"country":"DE","device":"web","amount":19.99}'
# Events are flushed after the flush interval (5 s by default) or when a batch is full.
curl 'localhost:8080/api/analytics/top?dimension=country&metric=revenue&limit=5'
```

## Endpoints
| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | /api/events | Queue one event. Returns 202 (queued, not yet stored) or 503 when the buffer is full |
| GET | /api/events/stats | Writer counters: buffered, written, rejected, failed attempts, dropped |
| GET | /api/analytics/timeseries | Events and revenue per `interval` (`minute`, `hour`, `day`) over `days`, optional `eventType` |
| GET | /api/analytics/top | Top `limit` groups of `dimension` (`country`, `device`, `event_type`) ranked by `metric` (`events`, `revenue`, `unique_users`) |
| GET | /api/analytics/daily-trend | Daily revenue with a rolling average over 7 rows (window function) |
| GET | /api/analytics/percentiles | Approximate p50/p90/p95/p99 of `amount` using `quantile` |
| GET | /api/analytics/daily-summary | Daily totals read from the SummingMergeTree target table |
| GET | /api/analytics/daily-unique-users | Daily distinct users read with `uniqMerge` |
| GET | /actuator/health | Health |

The API has no authentication. Protect it before exposing the service.

## Verification status
Docker is not installed on the machine where this module was written. The unit and MockMvc tests ran. The Testcontainers test (`ClickHouseIntegrationTest`) was skipped, so none of the SQL (DDL, materialized views, queries, inserts) has been executed against a real ClickHouse server. Run the integration test on a machine with Docker before relying on it.

## Blog Post
Full walkthrough: [ClickHouse for Java Developers](https://anupamsinha.github.io/posts/clickhouse-java-developers-analytics/)

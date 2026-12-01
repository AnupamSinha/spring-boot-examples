# DuckDB Analytics — Spring Boot
Embedded DuckDB inside a Spring Boot service: SQL over Parquet and CSV files, window functions, percentiles and pivots behind a REST API, safe Parquet exports, result streaming, and an analytics cache loaded from an OLTP database.

## Features
- DuckDB runs in-process through `org.duckdb:duckdb_jdbc` 2.0.1.0 (not managed by Spring Boot, so the version is set in the POM)
- Connection strategy for DuckDB's concurrency model: one root connection per database, and `DuckDBConnection.duplicate()` for every caller. All duplicates share one engine instance, so an in-memory database is visible to every connection (separate `jdbc:duckdb:` connections are separate databases; a test shows this). No connection pool is needed because a single query already uses all configured worker threads
- Deterministic sample sales dataset (default 100,000 orders) written to `sales.parquet` and `sales.csv` with `COPY ... TO`; every row is a closed formula of its order id, so expected aggregates can be computed independently
- Analytics run directly over the files with `read_parquet(?)` and `read_csv_auto(?)`:
  - `GROUP BY` revenue per country, category or customer, with sort and limit
  - daily revenue with a rolling 7-day average (window function)
  - top N orders per group (`row_number() OVER (PARTITION BY ...)`)
  - p50, p90 and p99 per group (`quantile_cont`)
  - pivot (revenue matrix of two dimensions)
- No SQL is built from request text. Values (file path, limits, dates, filters) are bound parameters. Column names, sort keys and the file format come from enum whitelists; anything else returns HTTP 400
- Parquet export to one fixed directory. The client sends only a name matching `[A-Za-z0-9][A-Za-z0-9_-]{0,63}`; the file is always `<export-dir>/<name>.parquet`, symbolic links are refused, writes are atomic, and the path reaches DuckDB as a bound parameter
- Result streaming: `/api/analytics/orders/stream` sends newline-delimited JSON while the JDBC result set is read lazily (`jdbc_stream_results`)
- Analytics cache next to OLTP: an in-memory H2 table (stand-in for PostgreSQL) is copied into a DuckDB table by a single writer, on a schedule or on demand. Dashboards read DuckDB; the cache is only as fresh as the last refresh
- Errors are returned as RFC 9457 problem responses

## Tech Stack
- Java 21
- Spring Boot 3.5.0
- Spring Web, Spring JDBC (`JdbcClient`), Bean Validation
- DuckDB JDBC 2.0.1.0
- H2 (OLTP stand-in)
- JUnit 5, MockMvc

## Running
```bash
# Run the application (generates the sample files on startup)
mvn spring-boot:run

# Persist the DuckDB database in a file instead of memory
DUCKDB_PATH=./data/analytics.duckdb mvn spring-boot:run

# Run the tests (no Docker or external database needed)
mvn test
```
DuckDB is embedded, so no docker-compose file or database server is needed. Generated files go to `./data` (git-ignored); exports go to `./data/exports`.

Try it:
```bash
curl 'http://localhost:8080/api/analytics/revenue?groupBy=country&sort=revenue&direction=desc&limit=5'
curl 'http://localhost:8080/api/analytics/daily?from=2024-01-01&to=2024-01-31'
curl -X POST localhost:8080/api/exports -H 'Content-Type: application/json' \
  -d '{"name":"by-country","dataset":"revenue-by-country","overwrite":true}'
```

## Endpoints
| Endpoint | Description |
|----------|-------------|
| GET /api/analytics/revenue | Orders, revenue and average order value per group. Params: `source` (`parquet`, `csv`), `groupBy` (`country`, `category`, `customer`), `sort` (`key`, `orders`, `revenue`, `average`), `direction` (`asc`, `desc`), `limit` (1..1000) |
| GET /api/analytics/daily | Daily revenue and rolling 7-day average. Params: `source`, `from`, `to` (ISO dates) |
| GET /api/analytics/top-orders | Largest `n` orders per group. Params: `source`, `groupBy`, `n` |
| GET /api/analytics/percentiles | p50, p90, p99 of the order amount per group. Params: `source`, `groupBy` |
| GET /api/analytics/pivot | Revenue matrix. Params: `source`, `rows`, `columns` (two different dimensions) |
| GET /api/analytics/orders/stream | Orders as NDJSON, streamed. Params: `source`, `country` (2 letters), `limit` |
| POST /api/dataset/generate | Regenerate the Parquet and CSV files. Param: `rows` |
| GET /api/dataset | Whether the sample files exist, and the export directory |
| POST /api/exports | Write a result to Parquet. Body: `name`, `dataset` (`revenue-by-country`, `revenue-by-category`, `daily-revenue`), `source`, `overwrite`. 201, 409 if it exists, 400 for an unsafe name |
| GET /api/exports | List exports |
| GET /api/exports/{name} | First rows of an export, read back from Parquet. Param: `limit` |
| GET /api/cache/status | Row count and last refresh time of the DuckDB cache |
| POST /api/cache/refresh | Reload the cache from the OLTP database |
| GET /api/cache/revenue-by-country | Revenue per country from the DuckDB cache (possibly stale) |
| GET /api/oltp/revenue-by-country | The same aggregate computed on the OLTP database (current) |
| POST /api/oltp/orders | Insert an order into the OLTP database; the cache does not see it until the next refresh |

### Concurrency notes
- Within one process, DuckDB connections created from the same database instance can read concurrently. This module runs a single writer at a time (a lock around the cache refresh), which swaps the cache table inside one transaction.
- Across processes, a database file is either opened read-write by one process or read-only by others. Opening the same file with a different configuration in the same process fails, so a read-only reader and a read-write writer cannot share a file inside one JVM; this is why the cache is written and read through the same data source.
- `?access_mode=read_only` appended to the JDBC URL is not an option: the driver treats it as part of the file name. This module sets the `duckdb.read_only` connection property when `duckdb.read-only=true`.

## Blog Post
Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/java-duckdb-analytical-queries/](https://anupamsinha.github.io/posts/java-duckdb-analytical-queries/)

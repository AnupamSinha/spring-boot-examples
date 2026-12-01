# PostgreSQL 17 Features — Spring Boot + JdbcClient

Small REST endpoints that exercise PostgreSQL 17 features from Spring Boot with `JdbcClient`: `MERGE ... RETURNING` with `merge_action()`, `WHEN NOT MATCHED BY SOURCE`, `JSON_TABLE`, `COPY ... ON_ERROR ignore`, the UUID extract functions and new monitoring views. Every statement also exists as plain SQL in `sql/`.

## Features
- `POST /api/inventory/shipments` merges shipment lines into `product_inventory` with one `MERGE ... RETURNING merge_action(), ...` statement and returns, per row, whether it was an INSERT, UPDATE or DELETE
- Optional `pruneEmpty` adds `WHEN NOT MATCHED BY SOURCE AND target.quantity = 0 THEN DELETE`; rows with stock that are missing from the shipment are left alone
- Lines with the same SKU are added together before the MERGE, because one MERGE cannot affect the same target row twice
- Events are stored in a `jsonb` column and read back with `JSON_TABLE`: one query extracts top-level fields (with `DEFAULT 'NONE' ON EMPTY` for a missing coupon), another flattens the `items` array with `FOR ORDINALITY`
- CSV bulk load uses `COPY ... FROM STDIN WITH (FORMAT csv, HEADER true, ON_ERROR ignore, LOG_VERBOSITY verbose)` through pgjdbc's `CopyManager`, so no file is needed on the database server
- `GET /api/pg/uuid` calls `uuid_extract_version()` and `uuid_extract_timestamp()`; `GET /api/pg/checkpointer` reads `pg_stat_checkpointer`; `GET /api/pg/wait-events` reads `pg_wait_events`
- Values are always bound as parameters. The MERGE text is fixed apart from generated parameter names (`sku0`, `name0`, ...)
- Features that need a cluster or a privileged setup (failover slots, incremental backup, `MAINTAIN`, `transaction_timeout`) are plain SQL/shell reference files in `sql/`

## Tech Stack
- Java 21
- Spring Boot 3.5.0
- Spring JDBC (`JdbcClient`) and HikariCP
- PostgreSQL 17, pgjdbc
- Testcontainers (PostgreSQL integration test)

## Running
```bash
# Start PostgreSQL 17; sql/00-schema.sql and sql/01-sample-data.sql are applied on first start
docker compose up -d

# Run the application
mvn spring-boot:run
```

```bash
# Merge a shipment: SKU-100 exists in the sample data (UPDATE), SKU-200 is new (INSERT)
curl -X POST http://localhost:8080/api/inventory/shipments \
  -H "Content-Type: application/json" \
  -d '{"lines":[{"sku":"SKU-100","name":"Widget A","quantity":50},{"sku":"SKU-200","name":"Widget B","quantity":30}],"pruneEmpty":false}'

# JSON_TABLE over the sample events
curl http://localhost:8080/api/events/items
curl http://localhost:8080/api/events/summary

# COPY ... ON_ERROR ignore: the row with "abc" in customer_id is skipped
curl -X POST http://localhost:8080/api/imports/orders -H "Content-Type: text/csv" \
  --data-binary $'order_id,customer_id,total,status\n1,10,19.99,NEW\n2,abc,5.00,NEW\n3,30,7.50,PAID\n'

# UUID functions and monitoring views
curl "http://localhost:8080/api/pg/uuid?value=C232AB00-9414-11EC-B3C8-9F6BDECED846"
curl http://localhost:8080/api/pg/checkpointer
curl "http://localhost:8080/api/pg/wait-events?name=ClientRead"
```

```bash
# Unit tests (no Docker needed). The PostgreSQL test is skipped when Docker is unavailable.
mvn test
```

The files in `sql/` can be run by hand with `psql` against the compose database (`psql -h localhost -U postgres -d pg17 -f sql/10-merge-returning.sql`, password `secret`). `10`, `11` and `30` modify data; `30` is a psql-only script. `60` and `61` create roles.

## Endpoints
| Endpoint | Description |
|----------|-------------|
| POST /api/inventory/shipments | Body `{lines:[{sku,name,quantity}], pruneEmpty}`; returns `rows` (`action`, `sku`, `name`, `quantity`) and `countByAction` |
| GET /api/inventory | Current inventory, ordered by SKU |
| POST /api/events | Store a JSON object (400 if it is not a JSON object); returns 201 with `{id}` |
| GET /api/events/items | `JSON_TABLE` flattening of `items` for `order_placed` events, with line totals |
| GET /api/events/summary | `JSON_TABLE` extraction of top-level fields, coupon defaults to `NONE` |
| POST /api/imports/orders | CSV (`text/csv`) with header `order_id,customer_id,total,status`; returns `rowsLoaded` and server `notices` |
| GET /api/pg/uuid?value= | `uuid_extract_version` and `uuid_extract_timestamp` of a UUID |
| GET /api/pg/checkpointer | Selected columns of `pg_stat_checkpointer` |
| GET /api/pg/wait-events?name= | Rows of `pg_wait_events`, optionally for one wait event name |

## SQL files
| File | Content | Used by Java |
|------|---------|--------------|
| `00-schema.sql`, `01-sample-data.sql` | Tables and sample rows (mounted by docker-compose; the integration test applies `00-schema.sql`) | yes |
| `10-merge-returning.sql` | `MERGE ... RETURNING merge_action()` | `JdbcInventoryRepository` (parameterised variant) |
| `11-merge-not-matched-by-source.sql` | `WHEN NOT MATCHED BY SOURCE` | `JdbcInventoryRepository` with `pruneEmpty` |
| `20-json-table.sql`, `22-json-table-defaults.sql` | `JSON_TABLE` columns, `FOR ORDINALITY`, `DEFAULT ... ON EMPTY` | `JdbcEventRepository` |
| `21-json-table-nested.sql` | `NESTED PATH` | SQL only |
| `30-copy-on-error.sql` | `COPY ... ON_ERROR ignore`, psql script | `PgCopyBulkLoader` (same options, `STDIN` via `CopyManager`) |
| `40-uuid-functions.sql` | `uuid_extract_version`, `uuid_extract_timestamp` | `JdbcPgInfoRepository` |
| `50-monitoring-views.sql` | `pg_stat_checkpointer`, `pg_wait_events`, `pg_stat_progress_vacuum`, subscription views | checkpointer and wait events |
| `60-maintain-privilege.sql`, `61-transaction-timeout.sql` | `MAINTAIN` / `pg_maintain`, `transaction_timeout` | SQL only |
| `70-failover-slots.sql` | Failover slots, needs publisher + standby + subscriber | SQL only, reference |
| `80-incremental-backup.sh` | `pg_basebackup --incremental`, `pg_combinebackup`, reference | shell only, reference |

## Which version introduced what
Checked against the official PostgreSQL 17 release notes: [https://www.postgresql.org/docs/17/release-17.html](https://www.postgresql.org/docs/17/release-17.html), and the linked reference pages of the 17 documentation.

| Feature | Version | Note |
|---------|---------|------|
| `MERGE` command | 15 | Not new in 17 |
| `MERGE ... RETURNING` and `merge_action()` | 17 | Release notes, Data Types section |
| `WHEN NOT MATCHED BY SOURCE` | 17 | `WHEN NOT MATCHED` (same as `BY TARGET`) was already there and covers source rows with no target row |
| `MERGE` into updatable views | 17 | |
| `JSON_TABLE()` | 17 | Used in the `FROM` clause; also adds `NESTED PATH`, `FOR ORDINALITY`, `EXISTS` columns |
| `JSON()`, `JSON_SCALAR()`, `JSON_SERIALIZE()`, `JSON_EXISTS()`, `JSON_QUERY()`, `JSON_VALUE()` | 17 | |
| `COPY ... ON_ERROR ignore`, `LOG_VERBOSITY`, `pg_stat_progress_copy.tuples_skipped` | 17 | Skips only rows with input conversion errors; messages are NOTICEs |
| Incremental backup: `pg_basebackup --incremental`, `pg_combinebackup`, `summarize_wal` | 17 | `--incremental` takes the earlier backup's `backup_manifest`; needs `summarize_wal = on` |
| Logical slot failover: `failover` option of `CREATE/ALTER SUBSCRIPTION`, `sync_replication_slots`, `pg_sync_replication_slots()`, `synchronized_standby_slots` | 17 | |
| `pg_createsubscriber` | 17 | Creates a logical replica from a physical standby |
| `pg_upgrade` keeps logical slots and subscription state | 17 | Release notes: only when the old cluster is version 17 or later |
| `pg_stat_subscription.worker_type` | 17 | |
| New vacuum dead-tuple storage, no 1 GB cap on `maintenance_work_mem`/`autovacuum_work_mem` | 17 | Release notes: more efficient tuple reference storage |
| `pg_stat_progress_vacuum`: `max_dead_tuple_bytes`, `num_dead_item_ids`, `dead_tuple_bytes`, `indexes_total`, `indexes_processed` | 17 | |
| btree search for a set of values (`IN` with constants) | 17 | Release notes say "more efficiently find a set of values" |
| `uuid_extract_timestamp()`, `uuid_extract_version()` | 17 | In 17 the timestamp is documented for version 1 UUIDs only |
| `pg_stat_checkpointer` | 17 | Columns moved out of `pg_stat_bgwriter` |
| `pg_wait_events` | 17 | Columns are `type`, `name`, `description` |
| `transaction_timeout` | 17 | The docs advise against setting it in `postgresql.conf` |
| `MAINTAIN` privilege, `pg_maintain` role | 17 | |
| `sslnegotiation=direct` (libpq) | 17 | Client option; pgjdbc support not verified here |
| `IS [NOT] NULL` simplification on `NOT NULL` columns, partition pruning on `IS [NOT] UNKNOWN`, correlated `IN` to join, parallel BRIN build, `io_combine_limit` | 17 | Optimizer and I/O items from the release notes |

## Limits of this example
- The SQL has not been executed. Docker is not available in the environment where this module was written, so `Postgres17IntegrationTest` was skipped (12 tests). Statement syntax was checked against the PostgreSQL 17 documentation by reading, not by running. Run `mvn test` with Docker to execute it.
- `ON_ERROR ignore` does not skip constraint violations (for example a duplicate `order_id`) or rows with a wrong number of columns; the COPY aborts and the endpoint answers 422. The test for that behaviour is part of the unexecuted integration test.
- `notices` in the import response comes from `Connection.getWarnings()`. Whether pgjdbc surfaces COPY NOTICE messages there has not been verified.
- Failover slots, incremental backup, `MAINTAIN` and `transaction_timeout` are reference SQL or shell. The `MAINTAIN` and `transaction_timeout` files are run by the integration test; failover and backup files are not run anywhere.
- The `pruneEmpty` rule deletes zero-quantity rows missing from the request; it is an example rule, not a recommendation.
- There is no authentication on any endpoint.

## Blog Post
Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/postgresql17-features-java-developers/](https://anupamsinha.github.io/posts/postgresql17-features-java-developers/)

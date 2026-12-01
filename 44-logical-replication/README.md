# PostgreSQL Logical Replication Migration Lab — Spring Boot Cutover
A migration lab for moving a database from PostgreSQL 14 to PostgreSQL 17 with logical replication. Two PostgreSQL servers run in Docker, numbered shell and SQL scripts walk through publication, subscription, sync wait, lag monitoring, sequence catch-up, verification, cutover and rollback, and a small Spring Boot application shows the application side of the cutover: a routing `DataSource`, a write-pause gate, a switch state machine, a verification service and a lag endpoint.
## Features
- `docker-compose.yml` starts a **source** (`postgres:14`, `wal_level=logical`, port 5441, seeded) and a **target** (`postgres:17`, empty, port 5442). Both image tags exist on Docker Hub
- `scripts/` holds one runnable step per file, `01` to `11`, with the SQL in `scripts/sql/`. Steps that change state (`07`, `09`, `10`, `11`) are dry runs unless `EXECUTE=1` is set
- The cutover runbook blocks writes on the source, captures the WAL position, waits until the subscription slot has confirmed it, copies the sequence positions, compares row counts and checksums, drops the forward subscription and creates reverse replication (target to source) before the target takes writes
- The rollback runbook uses that reverse replication to bring the old database up to date, then moves writes back
- `RoutingDataSource` sends a thread to the database it is pinned to (a write inside the gate) and every other caller to the active database
- `WriteGate` admits writes, holds them while a switch runs, waits for admitted writes to finish and only then changes the active database. A write cannot start on one database and finish on the other
- `CutoverStateMachine` (STEADY, DRAINING, CATCHING_UP, VERIFYING, SWITCHING) has no I/O. `CutoverCoordinator` drives it and abandons the switch, with the gate reopened and the active database unchanged, on any failure
- `LagInterpreter` turns a `pg_replication_slots` reading into a verdict: missing, lost, inactive, WAL retention, lagging or healthy
- `VerificationService` compares row count and an order-independent checksum per table across two `DataSource`s. The same checksum expression is in `scripts/sql/08-checksums.sql`
- The gate, the state machine, the comparator and the interpreter take their collaborators as interfaces, so the unit tests use fakes and need no database
## Tech Stack
- Java 21
- Spring Boot 3.5.0 (Web, JDBC, Actuator)
- PostgreSQL 14 (publisher) and 17 (subscriber), pgjdbc
- Docker Compose, bash, psql
- Testcontainers (two-container integration test)
## Running
```bash
# Start both servers. The source is seeded by docker/source-init on first start.
docker compose up -d
# Run the application. It reads from the active database (SOURCE at start) and connects lazily.
mvn spring-boot:run
```
```bash
# Migration steps, from the scripts directory. Needs psql and pg_dump (version 14 or newer) on the PATH.
cd scripts
./01-check-prerequisites.sh
./02-create-target-schema.sh
./03-create-publication.sh
./04-create-subscription.sh
./05-wait-for-sync.sh
./06-monitor-lag.sh                # add WATCH=5 to repeat every 5 seconds
./08-verify.sh                     # expect differences while the source takes writes
./07-sync-sequences.sh             # prints the setval statements; EXECUTE=1 applies them
./09-cutover-runbook.sh            # dry run; EXECUTE=1 runs it
./10-rollback-runbook.sh           # dry run; EXECUTE=1 runs it
./11-cleanup.sh                    # dry run; EXECUTE=1 runs it
```
```bash
# Sample workload and operations through the application
curl -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d '{"userId":7,"totalCents":500}'
curl http://localhost:8080/api/orders/count
curl http://localhost:8080/api/replication/lag
curl http://localhost:8080/api/verification
curl http://localhost:8080/actuator/cutover
curl -X POST http://localhost:8080/actuator/cutover -H "Content-Type: application/json" -d '{"target":"TARGET"}'
```
```bash
# Unit tests (no Docker needed). The two-container test is skipped when Docker is unavailable.
mvn test
```
Defaults are in `src/main/resources/application.yml` under `app.replication`. Start with `--app.replication.initial-active=TARGET` to point the application at the new database after the runbook. The scripts read their settings from environment variables (see `scripts/00-env.sh`). Passwords in this lab are for local use only.
## Endpoints
| Endpoint | Description |
|----------|-------------|
| POST /api/orders | Body `{userId,totalCents}`. Writes through the gate; 201 with `{id, database}`, 400 for invalid input, 422 for a constraint violation, 503 with `Retry-After` while a switch holds the gate |
| GET /api/orders/{id} | Reads from the active database; 404 if missing |
| GET /api/orders/count | Row count on the active database |
| GET /api/replication/lag?publisher=&slot= | Reads `pg_replication_slots` and `pg_stat_replication` on the publisher (default `SOURCE`, forward slot; `publisher=TARGET` reads the reverse slot) and returns the raw reading plus the verdict |
| GET /api/verification | Row count and checksum of the configured tables on both databases, with the per-table result |
| GET /actuator/cutover | Phase, active database, gate state, in-flight writes, outcome of the last attempt |
| POST /actuator/cutover | Body `{"target":"TARGET"}` or `SOURCE`. Runs the switch and answers when it is done: 200 switched, 409 refused or abandoned (nothing changed), 400 unknown database |
## Scripts
| File | Purpose |
|------|---------|
| `00-env.sh` | Shared settings and helpers (sourced) |
| `01-check-prerequisites.sh` | `wal_level`, tables without a usable replica identity, unlogged tables, large objects, sequences, replication roles |
| `02-create-target-schema.sh` | `pg_dump --schema-only` from source into target |
| `03-create-publication.sh` | `CREATE PUBLICATION pub_migrate FOR TABLE ...` |
| `04-create-subscription.sh` | `CREATE SUBSCRIPTION sub_migrate ...` with `copy_data = true` |
| `05-wait-for-sync.sh` | Polls `pg_subscription_rel` until every table is in state `r` |
| `06-monitor-lag.sh` | Slots, `wal_status`, retained and unconfirmed WAL, `pg_stat_replication`, `pg_stat_subscription` |
| `07-sync-sequences.sh` | Generates and applies `setval` statements from the departing to the entering database |
| `08-verify.sh` | Row counts and per-table checksums on both sides, exit 1 on a difference |
| `09-cutover-runbook.sh` | Block writes, capture LSN, wait for catch-up, sequences, verify, drop forward subscription, reverse replication |
| `10-rollback-runbook.sh` | The same sequence in the other direction |
| `11-cleanup.sh` | Drop leftover subscription, publications; list remaining slots |
## What was checked against the PostgreSQL documentation
Read against the PostgreSQL 17 documentation (logical replication restrictions, `CREATE PUBLICATION`, `DROP SUBSCRIPTION`, `pg_replication_slots`, `pg_stat_subscription`, `pg_hba.conf`). The current documentation was read for sequences.
| Topic | What the documentation says | Where it shows up here |
|-------|-----------------------------|------------------------|
| DDL | Not replicated. Schema is copied by hand with `pg_dump --schema-only`. Additive changes are best applied to the subscriber first | `02-create-target-schema.sh` |
| Sequences | Rows of serial and identity columns replicate, the sequence values do not. `ALTER SUBSCRIPTION ... REFRESH SEQUENCES` needs a publisher on PostgreSQL 19 or later, so it is not an option for 14 to 17 | `07-sync-sequences.sh`, `JdbcSequenceSynchronizer` |
| `TRUNCATE` | Replicated when the publication publishes it (it does by default). With foreign keys, the subscriber truncates the same group of tables, and fails if a table in that group is not part of the subscription | `publish = 'insert, update, delete, truncate'` in `03-create-publication.sql` |
| Large objects | Not replicated, no workaround other than normal tables | check 4 in `01-source-prerequisites.sql` |
| Other relations | Only tables, including partitioned tables. Views, materialized views, foreign tables, temporary and unlogged tables cannot be published | check 3 in `01-source-prerequisites.sql` |
| Replica identity | A published table needs one to publish `UPDATE` and `DELETE`. Default is the primary key. Without it, those statements fail **on the publisher** | check 2 in `01-source-prerequisites.sql` |
| `FOR ALL TABLES` | Requires a superuser | explicit table list in `03-create-publication.sql` |
| Different major versions | Supported use case of logical replication | PostgreSQL 14 to 17 in `docker-compose.yml` |
| Publisher settings | `wal_level = logical`; `max_replication_slots` at least the number of subscriptions plus a reserve for table sync; `max_wal_senders` at least that plus physical replicas | `docker-compose.yml`, check 1 |
| `pg_hba.conf` | The database keyword `replication` matches **physical** replication connections only, not logical ones. A logical subscription connects to a named database, so a rule for that database (or `all`) is needed | the lab relies on the Docker image's default `pg_hba.conf`, which has not been inspected here; real servers need an explicit rule |
| Slot WAL retention | A slot keeps the WAL its subscriber has not confirmed. `max_slot_wal_keep_size` (default -1, unlimited) caps this. A slot past the cap is `unreserved` and then `lost`, not "inactive". `safe_wal_size` is NULL when the setting is -1 | `06-lag-source.sql`, `LagInterpreter` |
| `pg_stat_subscription` | `latest_end_lsn` and `latest_end_time` are what the worker last **reported** to the publisher, not the last applied change and not a lag measure. On an idle system `latest_end_time` ages | `06-lag-target.sql` shows the columns without computing a lag |
| `DROP SUBSCRIPTION` | Not allowed in a transaction block while it owns a remote slot. It connects to the publisher to drop the slot and fails if it cannot; then `DISABLE` and `SET (slot_name = NONE)` first and drop the slot by hand | `09-drop-forward-subscription.sql` |
## Limits of this example
- **Nothing that needs Docker or a PostgreSQL server was run.** Docker is not installed in the environment where this module was written. The shell scripts were syntax-checked with `bash -n` only. The SQL in `scripts/sql/` and `docker/` was never executed, and `LogicalReplicationIntegrationTest` (7 tests) was skipped. Run `mvn test` with Docker to execute that test, and walk through the scripts once before relying on them
- The unit tests, the `MockMvc` tests and the context-wiring test did run. They use fakes and an in-memory model. The JDBC classes (`JdbcReplicationProbe`, `JdbcSequenceSynchronizer`, `JdbcTableDigestReader`, `JdbcOrderStore`) are only exercised by the skipped integration test
- The checksum is the sum of the first 64 bits of `md5(row::text)` per row. It depends on column order and text formats (pinned in the SQL and the Java reader). It is a divergence check, not a proof of equality
- The "confirmed LSN is at or past the captured LSN" catch-up test assumes the subscriber confirms positions while idle. This was not observed on a running server. The runbook waits with a timeout (`WAIT_TIMEOUT`) and stops if it is not reached
- `pg_stat_replication` lag columns are NULL on an idle logical connection, so the lag report treats NULL as unknown
- The application switch (`POST /actuator/cutover`) only moves application traffic. It does not drop the forward subscription or create reverse replication, because the application role has no rights for that. After it opens the gate, writes reach the target while the forward subscription may still exist, and nothing flows back to the source. For a real cutover use `09-cutover-runbook.sh`, which creates reverse replication before the application is repointed. Use the endpoint to rehearse the pause, drain, catch-up wait, sequence sync, verification and switch
- Writes that do not go through `WriteExecutor` (other applications, `psql`) are not held by the gate. Only the database-level `REVOKE` in `09-block-writes.sql` stops them, and it works for privileges granted directly to the role, not for privileges inherited from `PUBLIC` or a group role
- There is no authentication on any endpoint. The lab roles and passwords are examples
## Blog Post
Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/postgresql-logical-replication-zero-downtime/](https://anupamsinha.github.io/posts/postgresql-logical-replication-zero-downtime/)

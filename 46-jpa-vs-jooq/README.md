# JPA vs jOOQ vs JDBC — Spring Boot
One small domain (customers, orders, order items) implemented four times behind the same `OrderService` interface: Spring Data JPA, jOOQ, `JdbcClient` and Spring Data JDBC. Tests prove the four return identical results and show where each tool hides or exposes SQL.
## Features
- Four implementations of one interface (`OrderService`): find by id, top customers (GROUP BY + JOIN), monthly revenue with a `LAG` window function, batch insert, keyset pagination, dynamic filtering, optimistic locking, pending orders
- `EquivalenceTest`: all four return equal results on the same deterministic dataset, and each query is also checked against an oracle computed in plain Java
- JPA N+1 walkthrough (`JpaPendingOrders`): the naive version and four fixes (entity graph, `JOIN FETCH`, batch fetching, DTO projection); `NPlusOneTest` asserts statement counts from Hibernate Statistics (`getPrepareStatementCount`)
- JPA batch insert with `IDENTITY` vs `SEQUENCE` ids under the same `hibernate.jdbc.batch_size`; `BatchInsertTest` asserts statement counts, not time
- jOOQ code generation inside the Maven build, without a database: `jooq-meta-extensions` `DDLDatabase` parses `src/main/resources/schema.sql`; the same file initialises the application database
- Keyset pagination in all four (jOOQ `seek`, row value comparison in SQL, expanded predicate in JPQL); the test cuts pages through groups of rows that share one timestamp
- Optimistic locking: `@Version` in JPA and Spring Data JDBC, hand-written `WHERE version = ?` in jOOQ and JdbcClient; tests include a two-thread race where exactly one writer wins
- Mixing example (`MixedOrderService`): JPA writes and jOOQ reads in one transaction on one DataSource; `TransactionSharingTest` proves it with a second connection that cannot see the uncommitted row, and shows the flush and stale-entity edge cases
- `ddl-auto: validate`: Hibernate checks the entities against `schema.sql` at startup
## Tech Stack
- Java 21
- Spring Boot 3.5.0 (jOOQ 3.19.x as managed by the Boot BOM, Hibernate 6.6.x)
- Spring Web, Spring Data JPA, Spring Data JDBC, `JdbcClient`, jOOQ
- H2 in PostgreSQL mode (in-memory)
- JUnit 5, AssertJ, MockMvc
## Running
```bash
# Generate the jOOQ classes, start the application and load the sample data
mvn spring-boot:run

# Run the tests (no Docker, no external services; jOOQ code generation runs first)
mvn test

# Build the jar
mvn -DskipTests package
```
The jOOQ classes are generated into `target/generated-sources/jooq` during `generate-sources`. They are not checked in. Change `schema.sql`, rebuild, and any query that no longer matches fails to compile.

Try the same request against each implementation:
```bash
for impl in jpa jooq jdbc-client spring-data-jdbc; do
  curl -s "localhost:8080/api/$impl/reports/top-customers?since=2025-02-01T00:00:00Z&limit=3"; echo
done
```
## Endpoints
`{impl}` is one of `jpa`, `jooq`, `jdbc-client`, `spring-data-jdbc`. The sample data (12 customers, 60 orders, January to April 2025) is loaded at startup.

| Endpoint | Description |
|----------|-------------|
| GET /api/{impl}/orders/{id} | One order with customer email and items; 404 if missing |
| GET /api/{impl}/orders?status=&customerId=&createdFrom=&limit= | Dynamic filtering, newest first |
| GET /api/{impl}/orders/page?afterCreatedAt=&afterId=&size= | Keyset pagination; the response carries the cursor for the next page |
| GET /api/{impl}/orders/pending | Pending orders with customer email and item count |
| GET /api/{impl}/reports/top-customers?since=&limit= | Customers ranked by spend (cancelled orders excluded) |
| GET /api/{impl}/reports/monthly-revenue?from=&to= | Revenue per month with the previous month's revenue (`LAG`) |
| PUT /api/{impl}/orders/{id}/status | Body `{"status":"SHIPPED","version":0}`; 409 if the version is stale |

## Layout
| Package | Contents |
|---------|----------|
| `domain` | `OrderService` and the records every implementation returns |
| `jpa` | Entities, `JpaOrderRepository`, `JpaOrderService`, `JpaPendingOrders` (N+1 and fixes), `JpaBatchWriter` (IDENTITY vs SEQUENCE) |
| `jooq` | `JooqOrderService`; generated classes land in `jooq.generated` at build time |
| `jdbcclient` | `JdbcClientOrderService` |
| `springdatajdbc` | Aggregates, repositories, row mappers, `SpringDataJdbcOrderService`, `SpringDataJdbcConfig` |
| `mixed` | `MixedOrderService`: JPA writes, jOOQ reads, one transaction |
| `web` | Controller and implementation registry |
| `seed` | Deterministic sample data loader |

## Things this module found
- **Spring Data JDBC force-quotes identifiers.** It renders `"orders"` in lower case, which does not match unquoted DDL on H2 (upper case). `SpringDataJdbcConfig` turns force-quoting off.
- **H2 rejects `LAG(SUM(x)) OVER (ORDER BY date_trunc(...))` on the grouped query itself** ("must be in the GROUP BY list"). All four implementations aggregate in a derived table and apply `LAG` one level up. This was observed on H2 2.3.x only; PostgreSQL was not tested.
- **`ResultSet.wasNull()` refers to the last column read.** In `JdbcClientOrderService` the `LAG` column is read into a local first; reading it inline inside a constructor call returned `0` instead of `null` until a test caught it.
- **A saved Spring Data JDBC aggregate rewrites its children.** The module uses two aggregates over `orders`: `OrderHeader` (writes, `@Version`) and `OrderWithItems` (reads).
- **`JdbcClient` has no batch method.** The batch insert uses the `JdbcTemplate` it wraps.
- **An entity graph on the customer alone does not fix the pending-orders N+1.** The item collections stay lazy, so the test sees `1 + orders` statements until the items are fetched too.

## Blog Post
Full explanation and comparison:
[https://anupamsinha.github.io/posts/death-of-jpa-orm-question/](https://anupamsinha.github.io/posts/death-of-jpa-orm-question/)

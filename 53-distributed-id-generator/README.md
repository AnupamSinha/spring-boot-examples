# Distributed ID Generator — Spring Boot
Snowflake, UUID v7 (RFC 9562), and segment-based ID generation in plain Java, exposed through a small Spring Boot REST API.
## Features
- Snowflake generator: 41-bit timestamp (custom epoch 2020-01-01T00:00:00Z), 10-bit machine ID, 12-bit sequence
- Injectable `java.time.Clock`; thread-safe via `synchronized`
- Clock regression handling: regressions up to `idgen.max-backward-ms` (default 5 ms) are waited out, larger ones throw
- Sequence exhaustion within one millisecond waits for the next millisecond
- Snowflake decoder (timestamp, machine ID, sequence)
- Monotonic UUID v7 generator per RFC 9562: correct version (`0111`) and variant (`10`) bits, 12-bit `rand_a` used as a counter, 62 random bits in `rand_b`
- Segment (Leaf / hi-lo style) allocator behind a `SegmentStore` interface, with an in-memory store
- Machine ID read from `idgen.machine-id` and validated at startup (0..1023); the application fails to start if it is missing or out of range
- Snowflake IDs returned as JSON strings (see below)
## Tech Stack
- Java 21
- Spring Boot 3.5.0
- Spring Web
- JUnit 5, MockMvc
## Running
```bash
# Run the application (machine ID defaults to 1)
mvn spring-boot:run

# Run with a specific machine ID
MACHINE_ID=7 mvn spring-boot:run

# Run the tests (no Docker or database needed)
mvn test
```
No external infrastructure is needed. The segment allocator ships with an in-memory store only; a database-backed store would implement `SegmentStore` with a single atomic `UPDATE ... RETURNING` statement.
## Endpoints
| Endpoint | Description |
|----------|-------------|
| GET /api/ids/snowflake | New Snowflake ID, e.g. `{"id":"4194304000028677"}` |
| GET /api/ids/uuidv7 | New UUID v7, e.g. `{"id":"018f4a7e-1c3b-7abc-8def-0123456789ab"}` |
| GET /api/ids/snowflake/{id}/decode | Timestamp, machine ID and sequence of a Snowflake ID; 400 for a non-numeric or negative value |

### Why Snowflake IDs are JSON strings
JavaScript parses JSON numbers as 64-bit floating-point values, which represent integers exactly only up to 2^53 - 1 (`Number.MAX_SAFE_INTEGER`). A Snowflake ID uses up to 63 bits, so a browser would silently round a numeric ID to a different value. The API sends IDs as strings and accepts them as strings in the decode path.
## Blog Post
Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/distributed-id-generator-snowflake-uuid/](https://anupamsinha.github.io/posts/distributed-id-generator-snowflake-uuid/)

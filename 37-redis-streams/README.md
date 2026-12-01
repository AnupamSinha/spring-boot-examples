# Redis Streams with Spring Boot — Kafka Alternative for Small Pipelines

Event passing over a Redis Stream with a consumer group: at-least-once delivery with XACK, recovery of stuck messages with XPENDING + XCLAIM, a retry limit with a dead-letter stream, and an idempotent consumer.

## Features

- Producer: `XADD` with `MAXLEN ~` (approximate trimming) in the same command
- Consumer group created on startup with `XGROUP CREATE ... MKSTREAM`; a `BUSYGROUP` reply (group exists) is tolerated
- `StreamMessageListenerContainer` subscription that reads new entries, does not auto-acknowledge, and keeps running after a listener error
- `XACK` only after the message was processed
- Recovery job (`@Scheduled`): `XPENDING` lists pending entries, entries idle longer than `claim-min-idle` are taken with `XCLAIM` and handled again
- Retry limit: the attempt count is the delivery count Redis keeps in the pending list (first read = 1, each `XCLAIM` adds 1). When a failing message reaches `max-attempts` it is copied to a dead-letter stream with error details and acknowledged. A payload that cannot be decoded is dead-lettered immediately
- Idempotent consumer: processed order IDs are kept in Redis keys with a 24 hour TTL; a redelivered duplicate is acknowledged, not processed again
- Graceful shutdown: `server.shutdown=graceful`, the listener container stops reading first, the listener executor waits for the in-flight message. Unacknowledged messages stay pending for recovery. The consumer is not deleted from the group on shutdown
- REST endpoints to publish an order and inspect stream length, pending summary, pending rows and the dead-letter stream
- Retry, claim and idempotency logic sits behind a `StreamOps` interface and is tested against an in-memory fake without Redis

## Tech Stack

- Java 21
- Spring Boot 3.5.0
- Spring Data Redis (Lettuce)
- Redis 7
- Testcontainers (Redis integration tests)

## Running

```bash
# Start Redis 7 (AOF enabled, noeviction)
docker compose up -d

# Run the application
mvn spring-boot:run
```

```bash
# Publish a good order and a poison order (the order ID POISON always fails in the demo processor)
curl -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" \
  -d '{"orderId":"ORD-001","customerId":"c1","totalAmount":149.99,"items":[]}'
curl -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" \
  -d '{"orderId":"POISON","customerId":"c1","totalAmount":1,"items":[]}'

# Inspect
curl http://localhost:8080/api/stream
curl http://localhost:8080/api/stream/pending
curl http://localhost:8080/api/stream/dead-letter
```

The poison order is delivered once, then claimed by the recovery job after `claim-min-idle` (30s by default) and dead-lettered once `max-attempts` (3) deliveries have failed.

```bash
# Unit tests (no Docker needed). The Redis tests are skipped when Docker is unavailable.
mvn test
```

## Endpoints

| Endpoint | Description |
|----------|-------------|
| POST /api/orders | Appends an order event to the stream (`202`, returns the stream entry ID). `orderId` is required |
| GET /api/stream | Stream length, dead-letter stream length, `XPENDING` summary for the group |
| GET /api/stream/pending?limit=20 | Pending entries with owner, idle time and delivery count |
| GET /api/stream/dead-letter?limit=20 | Oldest dead-letter entries |

## Limits of this example

- Idempotency: the processed marker is written after the processor returns. A crash between the two can process a message twice, so real processors should tolerate that.
- Retries are driven by the recovery job, so the delay between attempts is at least `claim-min-idle`. A handler that runs longer than `claim-min-idle` can be claimed while still running.
- Time-based trimming (`XTRIM MINID`) is not implemented: Spring Data Redis 3.5.0's `StreamOperations.trim` only supports `MAXLEN`.
- The Redis-backed code (`RedisStreamOps`, listener container wiring, the end-to-end application test) needs Docker to be exercised. The unit tests use an in-memory fake, which models the semantics the code relies on but is not Redis.
- No sharding across multiple stream keys and no metrics.

## Blog Post

Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/spring-boot-redis-streams-kafka-alternative/](https://anupamsinha.github.io/posts/spring-boot-redis-streams-kafka-alternative/)

# Task Queue — Spring Boot + Redis

A Redis-backed task queue: producers enqueue typed tasks, workers on virtual threads run them, failed tasks retry with exponential backoff and jitter, and tasks that cannot succeed land in a dead-letter queue.

## Features

- Reliable hand-off: a Lua script uses `LMOVE` to move a task id from a ready list to a processing list and records a lease deadline in a sorted set, in one atomic step (`BRPOPLPUSH` is deprecated since Redis 6.2, so it is not used)
- Visibility timeout: a reaper returns tasks whose lease expired to the front of their ready queue; the claim counter is kept, so a task that keeps killing its worker is dead-lettered instead of looping
- Delayed tasks: a sorted set scored by run time, promoted by a Lua script that removes each id (`ZREM`) before pushing it, so two schedulers cannot promote the same task twice
- Priorities: `HIGH`, `NORMAL`, `LOW` lists, always drained in that order (strict priority, so `LOW` can starve while `HIGH` is busy)
- Retries: `min(maxDelay, baseDelay * 2^(attempt-1))`, reduced by up to `jitter` (a random fraction), so `maxDelay` is a hard cap
- Dead-letter queue with reason and attempt count, listing and requeue through the API
- At-least-once delivery. Enqueue-side idempotency keys (`Idempotency-Key` header) drop duplicate submissions inside a TTL window. Handlers still have to be idempotent (see below)
- Typed task registry: handlers are registered by type name and declare their payload class
- Worker pool on virtual threads with a hard concurrency limit; a task is only claimed when a slot is free
- Graceful shutdown: stop claiming, wait for running tasks up to `shutdown-timeout`, leave the rest leased for the reaper
- `TaskBroker` interface with a Redis implementation and an in-memory fake, so retry, reaper, priority and shutdown logic are unit-tested without Redis
- REST API to enqueue and to inspect ready (per priority), processing, delayed and dead-letter counts

## Tech Stack

- Java 21 (virtual threads)
- Spring Boot 3.5.0
- Spring Data Redis (Lettuce), Lua scripts
- Redis 7 (needs 6.2+ for `LMOVE`)
- Testcontainers (Redis integration test)

## Running

```bash
# Start Redis
docker compose up -d

# Run the application
mvn spring-boot:run

# Optional: run without Redis, state kept in this JVM only
mvn spring-boot:run -Dspring-boot.run.arguments=--task-queue.broker=memory
```

```bash
# Enqueue an email task (the handler only logs; it sends nothing)
curl -X POST localhost:8080/api/tasks -H 'Content-Type: application/json' \
  -d '{"type":"send-email","payload":{"to":"user@example.com","subject":"Welcome","body":"Hello"}}'

# High priority, up to 5 attempts, with an idempotency key
curl -X POST localhost:8080/api/tasks -H 'Content-Type: application/json' -H 'Idempotency-Key: welcome-42' \
  -d '{"type":"send-email","priority":"HIGH","maxAttempts":5,"payload":{"to":"admin@example.com","subject":"Alert","body":"Check"}}'

# Run in one hour
curl -X POST localhost:8080/api/tasks -H 'Content-Type: application/json' \
  -d '{"type":"generate-report","delaySeconds":3600,"priority":"LOW","payload":{"reportType":"monthly","format":"PDF"}}'

# A recipient of fail@example.com always fails: watch it retry, then land in the dead-letter queue
curl -X POST localhost:8080/api/tasks -H 'Content-Type: application/json' \
  -d '{"type":"send-email","payload":{"to":"fail@example.com","subject":"x","body":"y"}}'

curl localhost:8080/api/tasks/stats
curl localhost:8080/api/tasks/dead-letter
```

```bash
# Unit tests (no Docker needed). The Redis test is skipped when Docker is unavailable.
mvn test
```

## Endpoints

| Endpoint | Description |
|----------|-------------|
| POST /api/tasks | Enqueue. Body: `type`, `payload`, optional `priority` (HIGH/NORMAL/LOW), `maxAttempts`, `delaySeconds`. Optional header `Idempotency-Key`. 202 for a new task, 200 with `duplicate: true` for a repeated key, 400 for an unknown type or a payload the handler cannot read |
| GET /api/tasks/stats | Ready (high, normal, low, total), processing, delayed, dead-letter counts. Counts are read with separate commands, so they are not one consistent snapshot while workers run |
| GET /api/tasks/types | Registered task types |
| GET /api/tasks/dead-letter?limit=50 | Dead-lettered tasks, newest first, with reason and attempts |
| POST /api/tasks/dead-letter/{taskId}/requeue | Move a dead letter back to its ready queue with a fresh attempt counter |
| GET /actuator/health | Spring Boot health |

## Why handlers are registered by type, not called by reflection

The tempting design stores a class and method name (or a serialized object) in the task and has the worker invoke it. Anything that can write to the queue, such as a compromised producer, an exposed Redis, or an API that forwards user input, would then choose which code the workers run. That is remote code execution through deserialization or reflection, the same bug class as Java native serialization and Jackson default typing gadgets.

Here a task carries only a `type` string and a JSON payload:

- The type is a key into a map built at startup from `TaskHandler` beans. An unknown type is rejected at enqueue (HTTP 400) and dead-lettered if it still reaches a worker. Nothing resolves it to a class or a method.
- The payload is converted to the one class the matching handler declares in `payloadType()`. The queue's `ObjectMapper` has no default typing, so JSON cannot select a class, and unknown properties are rejected (an `@class` hint fails validation).
- Payloads are validated at enqueue time and again in the worker; a payload that does not convert is dead-lettered without retries.

This limits what a queue writer can do to "run a registered handler with a payload that parses". The handler still has to treat payload values as untrusted input. Redis access control remains your job.

## How the Redis side works

Keys share one prefix (`{tq}`, the hash tag keeps them in one Cluster slot):

| Key | Type | Content |
|-----|------|---------|
| `{tq}:ready:high\|normal\|low` | list | task ids; `LPUSH` in, workers take from the right (FIFO) |
| `{tq}:processing` | list | ids leased to workers (`LMOVE` target) |
| `{tq}:deadlines` | zset | id to lease deadline (ms) |
| `{tq}:delayed` | zset | id to run time (ms), used for delayed enqueues and retry backoff |
| `{tq}:tasks`, `{tq}:priority`, `{tq}:attempts` | hash | task JSON, priority slot, claim count by id |
| `{tq}:dead`, `{tq}:dead:data` | zset, hash | dead-letter ids by failure time, dead-letter JSON by id |
| `{tq}:idem:<key>` | string | task id, `SET NX PX` with the idempotency TTL |

The lists hold ids and the task JSON lives in a hash. Removing a finished task is `LREM` by id, which avoids the exact-JSON-match removal a list of JSON strings needs. Each state change (`enqueue`, `claim`, `ack`, `retry`, `dead_letter`, `requeue_dead`, `promote`, `reclaim`) is one script in `src/main/resources/scripts/`. Time is passed in by the application, so tests use a fake clock; only the idempotency-key expiry uses the Redis server clock.

## Delivery guarantees and limits of this example

- **At-least-once.** A task can run twice: the worker finished but crashed before the ack, or the lease expired while the handler was still running. Make handlers idempotent, for example with a unique constraint on a natural key. `TaskContext` gives a handler the task id, attempt number and idempotency key.
- **Set `visibility-timeout` longer than your slowest handler.** There is no lease renewal (heartbeat). A reclaimed task whose original worker is still running can run in parallel.
- **No lease token.** After a reclaim, a late worker's `ack`/`retry` is matched by task id, so if another worker has meanwhile re-claimed the same task, the late call can end that worker's lease. This is a known gap; a token per claim would close it.
- **Polling, not blocking.** Workers poll with `poll-interval` when the queues are empty. A blocking `BLMOVE` cannot honour three priority queues in one call, so the claim is a script.
- **Shutdown.** Running tasks get `shutdown-timeout` to finish. Tasks still running are interrupted and stay leased until the reaper reclaims them after `visibility-timeout`. If the JVM is killed outright, the same reaper path applies.
- **Redis durability** depends on your Redis config (the compose file turns on AOF with `everysec`, so up to about a second of writes can be lost on a crash).
- **Not tested against Redis Cluster.** The hash-tagged key names are meant to keep each script on one slot; this was not tried.
- The handlers `send-email` and `generate-report` are demos that only log.
- A corrupt task JSON in Redis (written by something other than this app) makes `claim` throw and the task is retried by the reaper without ever reaching the poison-message check.
- No metrics, no recurring (cron-style) schedules, no per-queue worker assignment.

## Blog Post

Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/distributed-task-queue-java/](https://anupamsinha.github.io/posts/distributed-task-queue-java/)

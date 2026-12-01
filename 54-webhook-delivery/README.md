# Spring Boot Webhook Delivery System
A DB-backed webhook delivery system on PostgreSQL. Events are written to an outbox in the same transaction as the domain change, fanned out to one delivery row per subscriber, claimed with `FOR UPDATE SKIP LOCKED` in a short transaction, delivered over HTTP outside any transaction, and recorded in a separate transaction. Delivery is at-least-once.

## Features
- Transactional outbox: order change and event committed together
- Fan-out in one SQL statement (idempotent via `UNIQUE (event_id, subscription_id)`)
- Row claiming with `UPDATE ... RETURNING` over `SELECT ... FOR UPDATE SKIP LOCKED`, plus a lease reaper
- Delivery via `RestClient` (Apache HttpClient 5) with connect/read timeouts, no redirects, no automatic retries
- Retry schedule with widening delays and jitter; `Retry-After` honored (capped)
- 2xx / 408 / 429 / 5xx / 4xx / 3xx classification, dead-letter status, replay endpoints
- HMAC-SHA256 signatures over `{timestamp}.{body}`, two-secret rotation, constant-time verifier helper
- SSRF protection: https required, no userinfo, loopback/private/link-local/CGNAT/ULA blocked, validated inside the HTTP client's DNS lookup
- Per-endpoint concurrency cap, per-node rate limit, and a database-backed circuit breaker
- Delivery attempt log table and Micrometer metrics

## Tech Stack
| Component | Version |
|-----------|---------|
| Java | 21 |
| Spring Boot | 3.5.0 |
| PostgreSQL | 16 |
| HTTP client | Apache HttpClient 5 via `RestClient` |
| Tests | JUnit 5, `MockRestServiceServer`, Testcontainers |

## Running
```bash
# Start PostgreSQL (schema is created from schema.sql at startup)
docker compose up -d

# Run the application
mvn spring-boot:run

# Tests (the Testcontainers test is skipped when Docker is unavailable)
mvn test
```

To deliver to a local server during development, start the app with `--webhook.allow-insecure-targets=true`. This disables the https and private-address checks. Never enable it in production.

## Endpoints
| Method | Endpoint                                              | Description                                   |
|--------|-------------------------------------------------------|-----------------------------------------------|
| POST   | /api/orders                                           | Create an order (`{"totalCents": 4599}`)       |
| POST   | /api/orders/{id}/ship                                 | Mark shipped and enqueue `order.shipped`      |
| POST   | /admin/webhooks/subscribe                             | Register a subscription, returns the secret   |
| POST   | /admin/webhooks/subscriptions/{id}/rotate-secret      | Rotate secret with a 24 hour overlap          |
| GET    | /admin/webhooks/deliveries/{id}/attempts              | Attempt history for a delivery                |
| POST   | /admin/webhooks/deliveries/{id}/replay                | Replay one dead-lettered delivery             |
| POST   | /admin/webhooks/subscriptions/{id}/replay             | Replay dead letters (`daysBack`, `perSecond`) |
| GET    | /actuator/metrics/webhook.deliveries                  | Delivery counters                             |

The admin endpoints have no authentication. Protect them before exposing the service.

## Blog Post
Full walkthrough: [Design a Webhook Delivery System](https://anupamsinha.github.io/posts/webhook-delivery-system-design/)

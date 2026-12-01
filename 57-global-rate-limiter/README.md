# Global Rate Limiter — Spring Boot + Redis
A two-tier rate limiter: each POP spends tokens from a locally held lease and renews it from a central Redis token bucket (atomic Lua script) when it runs low.
## Features
- Atomic token bucket in Lua (`scripts/token_bucket.lua`), loaded with `DefaultRedisScript`, partial grants, `now` passed from the app so tests can use a fake clock
- Quota-lease limiter: requests are served from a local balance, renewed from the central bucket at a low-water mark, one renewal at a time per key
- Documented over-limit bound: tokens held across N POPs are at most `N * (lowWater + leaseSize)`
- Fail-open, fail-closed or local-share fallback, chosen per policy
- `@RateLimited("policy")` annotation with policies defined in `application.yml`
- HTTP 429 with `Retry-After`, a JSON body, and `RateLimit` / `RateLimit-Policy` headers (IETF draft format, still a draft)
- Redis Cluster hash-tag key naming: `rl:{client}:policy:bucket|lease|renewing`
- In-memory `LeaseStore` and `CentralBucket` implementations, so most logic is tested without Redis
## Tech Stack
- Java 21
- Spring Boot 3.5.0
- Spring Data Redis (Lettuce)
- Redis 7
- Testcontainers (Redis integration test)
## Running
```bash
# Start two Redis instances: local (6379) and "central" (6380)
docker compose up -d
# Run the application
mvn spring-boot:run
# Optional: run without Redis, state kept in this JVM only
mvn spring-boot:run -Dspring-boot.run.arguments=--rate-limiter.store=memory
```
```bash
# Unit tests (no Docker needed). The Redis test is skipped when Docker is unavailable.
mvn test
```
## Endpoints
| Endpoint | Policy | On limiter failure | Description |
|----------|--------|--------------------|-------------|
| GET /api/public | None | n/a | Unrestricted endpoint |
| GET /api/standard | standard: burst 20, 10 tokens/s | Fail open | Default read-style limit |
| GET /api/login | login: burst 5, 1 token/s | Fail closed | Brute-force sensitive route |
| GET /api/report | report: burst 6, 3 tokens/s | Local share (limit / `pop-count`) | Expensive route |

Clients are identified by a SHA-256 hash of the `X-API-Key` header, or by remote address if absent.
## Limits of this example
- The lease balance in `RateLimit` headers is a hint for this POP, not a global figure.
- The Lua script has been tested against real Redis only by `TokenBucketScriptRedisTest`, which needs Docker.
- Leases are renewed in the background by an in-process executor; there is no metrics or shadow-mode support.
## Blog Post
Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/global-rate-limiter-edge-pops/](https://anupamsinha.github.io/posts/global-rate-limiter-edge-pops/)

# Virtual Threads in Production — Spring Boot
Runnable, testable examples of the practical lessons from the blog post: detecting thread pinning, bounding concurrency, failing fast on connection pool exhaustion, and monitoring virtual-thread usage. The module demonstrates techniques only. It makes no performance claims, so measure on your own workload.
## Features
- Pinning demo: the same blocking critical section guarded by `synchronized` and by `ReentrantLock`
- JFR-based pinning detector: runs a task on a virtual thread under a `jdk.jfr.Recording`, with the `jdk.VirtualThreadPinned` threshold set to zero, and returns the events (duration and top stack frames) read back with `RecordingFile`
- `BoundedConcurrencyExecutor`: a `Semaphore` in front of a virtual-thread-per-task executor; `submit` blocks when the limit is reached, permits are released on failure
- Fail-fast Hikari configuration in `application.yml` (pool size 20, `connection-timeout` 3000 ms, leak detection) on an in-memory H2 database
- `PoolExhaustionAdvice` maps `CannotGetJdbcConnectionException` and `SQLTransientConnectionException` to `503 Service Unavailable` with a `Retry-After` header
- `spring.threads.virtual.enabled=true`, with tests that check request threads are virtual when on and platform threads when off
- Monitoring: Micrometer meters `vtprod.requests{thread.type}` and `vtprod.requests.inflight`, plus the actuator endpoint `/actuator/vtthreads`
## Tech Stack
- Java 21 (compiled with `--release 21`)
- Spring Boot 3.5.0
- Spring Web, Actuator, JDBC (HikariCP), H2
- JUnit 5, AssertJ
## Running
```bash
# Run the application (no Docker or external database needed)
mvn spring-boot:run

# Run the tests
mvn test
```
### Looking for pinning outside the tests
```bash
# Print a stack trace to stderr each time a virtual thread blocks while pinned
java -Djdk.tracePinnedThreads=full -jar target/spring-boot-virtual-threads-production-1.0.0.jar

# Record JFR and list pinning events
java -XX:StartFlightRecording=filename=/tmp/app.jfr -jar target/spring-boot-virtual-threads-production-1.0.0.jar
jfr print --events jdk.VirtualThreadPinned /tmp/app.jfr
```
`-Djdk.tracePinnedThreads` prints traces on JDK 21 to 23. On JDK 24 it printed nothing in a local check, even for a case the JFR event reports as pinned (a blocking static initializer), so use the `jdk.VirtualThreadPinned` JFR event there.
## Endpoints
| Endpoint | Description |
|----------|-------------|
| GET /api/thread | Name of the request thread and whether it is virtual |
| GET /api/orders/{id} | Reads an order from H2; `503` + `Retry-After` when no connection is available within `connection-timeout`; `404` if unknown |
| GET /api/pinning/demo?mode=synchronized\|reentrant-lock | Runs the pinning probe under a JFR recording and returns the events (diagnostic, starts a recording per call) |
| GET /actuator/vtthreads | Requests handled on virtual and platform threads, virtual requests in flight, live platform thread count, scheduler system properties |
| GET /actuator/metrics/vtprod.requests | Micrometer counter, tag `thread.type` = `virtual` or `platform` |
## JDK version differences
Pinning behaviour depends on the JDK that runs the code, not on the `--release 21` compile target.
- JDK 21 to 23: blocking inside `synchronized` pins the carrier thread. The `synchronized` demo produces `jdk.VirtualThreadPinned` events.
- JDK 24 and later (JEP 491): a virtual thread can unmount while blocked inside `synchronized`, so the same demo produces no events. Pinning remains for some cases, for example blocking inside a static initializer or with a native frame on the stack. The detector test uses a static initializer to show the detector still works on JDK 24.
- The `ReentrantLock` variant does not pin on any version.
The tests encode this with `Assumptions` on `Runtime.version().feature()`: exactly one of the two `synchronized` tests runs, the other is reported as skipped.
## Not included: ScopedValue and StructuredTaskScope
Both are preview APIs on JDK 21 and still preview on JDK 24. javac accepts preview APIs only with `--enable-preview`, and `--enable-preview` requires `--release` to equal the running JDK's version, so the module cannot target Java 21 and use them. The preview API also changes between releases (for example the `StructuredTaskScope.Open()` style shown in the post comes from the JDK 25 preview, not JDK 21). Try them in a separate module that targets a specific JDK with `--enable-preview`.
## Notes on monitoring
The JDK has no supported API that counts live virtual threads: `Thread.getAllStackTraces()` and `ThreadMXBean` only see platform threads. The endpoint therefore reports application-level counters collected by a servlet filter. The virtual-thread scheduler is not `ForkJoinPool.commonPool()`. Its settings are the system properties `jdk.virtualThreadScheduler.parallelism`, `jdk.virtualThreadScheduler.maxPoolSize` and `jdk.virtualThreadScheduler.minRunnable`, which the endpoint reports when set.
## Blog Post
Full explanation and lessons learned:
[https://anupamsinha.github.io/posts/java-virtual-threads-production-lessons/](https://anupamsinha.github.io/posts/java-virtual-threads-production-lessons/)

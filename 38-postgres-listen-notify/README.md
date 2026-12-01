# PostgreSQL LISTEN/NOTIFY — Spring Boot + SSE
An `AFTER INSERT` trigger calls `pg_notify` with the row id. A dedicated JDBC connection listens, fetches the row by id, and pushes it to browsers over Server-Sent Events.
## Features
- Trigger function `notify_notification_insert()` sends only `{"id": N}`. PostgreSQL limits a NOTIFY payload to less than 8000 bytes (default configuration), so the row is fetched by id instead of being sent
- Dedicated listener connection opened with `DriverManager`, separate from the Hikari pool; reads with `PGConnection.getNotifications(timeout)` on its own platform thread
- Reconnect loop with exponential backoff (initial and maximum configurable), re-`LISTEN` on every new connection
- Catch-up after reconnect: rows with an id above the last delivered one are read from the table, because notifications sent while disconnected are not stored by PostgreSQL
- Delivered ids are remembered (bounded) so a row seen by both catch-up and a live notification is delivered once
- Payload validation: must be a JSON object with a positive integer `id`; anything else is logged and skipped
- SSE fan-out per user with `SseEmitter`; emitters whose send fails are removed, and all are completed on shutdown
- Listener logic sits behind small classes (`NotificationSource`, `NotificationStore`, `Sleeper`) with in-memory fakes in the tests
## Tech Stack
- Java 21
- Spring Boot 3.5.0
- Spring JDBC (`JdbcClient`) and HikariCP
- PostgreSQL 16, pgjdbc
- Testcontainers (PostgreSQL integration test)
## Running
```bash
# Start PostgreSQL; schema.sql (table, trigger function, trigger) is applied on first start
docker compose up -d
# Run the application
mvn spring-boot:run
```
```bash
# Open the stream (or http://localhost:8080/?userId=user-42 in a browser)
curl -N "http://localhost:8080/api/notifications/stream?userId=user-42"
# In another terminal, insert a notification
curl -X POST http://localhost:8080/api/notifications \
  -H "Content-Type: application/json" \
  -d '{"userId":"user-42","title":"New message","body":"Sarah sent you a message"}'
```
A direct `INSERT` from `psql` also reaches the stream, because the trigger runs in the database.
```bash
# Unit tests (no Docker needed). The PostgreSQL test is skipped when Docker is unavailable.
mvn test
```
## Endpoints
| Endpoint | Description |
|----------|-------------|
| POST /api/notifications | Insert a notification (`userId`, `title`, optional `body`); returns 201 with the row |
| GET /api/notifications/stream?userId= | SSE stream of new notifications for a user (event name `notification`, event id = row id) |
| GET /api/notifications/unread/{userId} | Unread notifications for a user, newest first |
## Configuration
| Property | Default | Meaning |
|----------|---------|---------|
| `listen.enabled` | `true` | Start the listener |
| `listen.channel` | `notifications_channel` | Channel to LISTEN on (lower-case letters, digits, underscore) |
| `listen.poll-timeout` | `1s` | Blocking time of one `getNotifications` call; also how fast shutdown takes effect |
| `listen.backoff-initial` / `listen.backoff-max` | `500ms` / `30s` | Reconnect delays |
| `listen.recent-capacity` | `1000` | Delivered ids remembered for de-duplication |
## Limits of this example
- Catch-up uses `id > lastSeen`. Sequence ids can commit out of order, so a lower id that commits after a higher one while the listener is disconnected can be missed by catch-up. Live notifications are not affected.
- After an application restart, history is not replayed; the baseline is the highest id at the first connection. Browsers that reconnect their SSE stream do not get missed events replayed either (`Last-Event-ID` is not used).
- Every application instance receives every notification and drops those without local subscribers.
- SSE sends run on the listener thread, so a stalled client connection can delay other deliveries until its write fails.
- The trigger, `LISTEN` and `getNotifications` against a real database are covered only by the Testcontainers test, which needs Docker and is skipped without it. No test drives the full HTTP to SSE path, or a real connection drop, against a running PostgreSQL.
- The notifications table has an `is_read` column and an unread query, but there is no endpoint to mark a row as read.
## Blog Post
Full explanation and system design walkthrough:
[https://anupamsinha.github.io/posts/postgresql-listen-notify-real-time-java/](https://anupamsinha.github.io/posts/postgresql-listen-notify-real-time-java/)

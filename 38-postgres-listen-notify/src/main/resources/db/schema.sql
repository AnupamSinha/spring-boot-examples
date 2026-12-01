-- Schema, trigger function and trigger for the LISTEN/NOTIFY example.
-- Applied by docker-compose (docker-entrypoint-initdb.d) and by the Testcontainers test.

CREATE TABLE IF NOT EXISTS notifications (
    id          BIGSERIAL PRIMARY KEY,
    user_id     VARCHAR(100) NOT NULL,
    title       VARCHAR(255) NOT NULL,
    body        TEXT,
    is_read     BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_unread
    ON notifications (user_id)
    WHERE is_read = FALSE;

-- The NOTIFY payload carries only the row id. PostgreSQL limits a payload to less than
-- 8000 bytes (default configuration), so the row itself is never sent. The Java listener
-- fetches the current row by id after the notification arrives.
CREATE OR REPLACE FUNCTION notify_notification_insert()
RETURNS TRIGGER AS $$
BEGIN
    PERFORM pg_notify('notifications_channel', json_build_object('id', NEW.id)::text);
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_notification_insert ON notifications;

-- AFTER INSERT: pg_notify is queued inside the inserting transaction and delivered on commit.
-- A rolled-back insert sends nothing.
CREATE TRIGGER trg_notification_insert
AFTER INSERT ON notifications
FOR EACH ROW
EXECUTE FUNCTION notify_notification_insert();

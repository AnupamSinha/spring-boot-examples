package com.anupam.listennotify.store;

import com.anupam.listennotify.model.Notification;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link NotificationStore} backed by {@link JdbcClient}. It must be given the pooled (application)
 * data source, never the connection used for LISTEN.
 *
 * @author Anupam
 */
public class JdbcNotificationStore implements NotificationStore {

    private static final String COLUMNS = "id, user_id, title, body, is_read, created_at";

    private static final RowMapper<Notification> MAPPER = (rs, i) -> new Notification(
            rs.getLong("id"),
            rs.getString("user_id"),
            rs.getString("title"),
            rs.getString("body"),
            rs.getBoolean("is_read"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    /**
     * Creates the store.
     *
     * @param jdbc JDBC client on the pooled data source
     */
    public JdbcNotificationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Notification insert(String userId, String title, String body) {
        return jdbc.sql("INSERT INTO notifications (user_id, title, body) "
                        + "VALUES (:userId, :title, CAST(:body AS TEXT)) RETURNING " + COLUMNS)
                .param("userId", userId)
                .param("title", title)
                .param("body", body)
                .query(MAPPER)
                .single();
    }

    @Override
    public Optional<Notification> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM notifications WHERE id = ?")
                .param(id)
                .query(MAPPER)
                .optional();
    }

    @Override
    public List<Notification> findAfter(long afterId, int limit) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM notifications WHERE id > ? ORDER BY id LIMIT ?")
                .param(afterId)
                .param(limit)
                .query(MAPPER)
                .list();
    }

    @Override
    public long maxId() {
        return jdbc.sql("SELECT COALESCE(MAX(id), 0) FROM notifications").query(Long.class).single();
    }

    @Override
    public List<Notification> findUnread(String userId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM notifications WHERE user_id = ? AND is_read = FALSE "
                        + "ORDER BY created_at DESC, id DESC")
                .param(userId)
                .query(MAPPER)
                .list();
    }
}

package com.anupam.listennotify.store;

import com.anupam.listennotify.model.Notification;
import java.util.List;
import java.util.Optional;

/**
 * Reads and writes notification rows. There is a JDBC implementation for the application and an
 * in-memory fake in the tests.
 *
 * @author Anupam
 */
public interface NotificationStore {

    /**
     * Inserts a notification. In PostgreSQL the trigger fires {@code pg_notify} for the new row.
     *
     * @param userId target user
     * @param title  title
     * @param body   optional body
     * @return the stored row
     */
    Notification insert(String userId, String title, String body);

    /**
     * Fetches the current state of one row.
     *
     * @param id row id
     * @return the row, or empty if it does not exist (for example it was deleted)
     */
    Optional<Notification> findById(long id);

    /**
     * Returns rows with an id greater than {@code afterId}, oldest first. Used to catch up after a reconnect.
     *
     * @param afterId exclusive lower bound
     * @param limit   maximum number of rows
     * @return rows ordered by id ascending
     */
    List<Notification> findAfter(long afterId, int limit);

    /**
     * Returns the highest id in the table.
     *
     * @return the highest id, or 0 if the table is empty
     */
    long maxId();

    /**
     * Returns unread rows for a user, newest first.
     *
     * @param userId user id
     * @return unread rows
     */
    List<Notification> findUnread(String userId);
}

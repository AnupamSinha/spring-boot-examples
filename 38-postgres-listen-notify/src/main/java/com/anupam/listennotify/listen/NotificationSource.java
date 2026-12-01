package com.anupam.listennotify.listen;

import java.time.Duration;
import java.util.List;

/**
 * A connection that is subscribed to a notification channel. The PostgreSQL implementation uses one
 * dedicated JDBC connection; tests use an in-memory fake.
 *
 * @author Anupam
 */
public interface NotificationSource extends AutoCloseable {

    /**
     * Connects and subscribes (LISTEN). Called once per instance.
     *
     * @throws Exception if the connection or the subscription fails
     */
    void open() throws Exception;

    /**
     * Waits up to {@code timeout} for notifications.
     *
     * @param timeout maximum wait, must be positive
     * @return payloads received, empty if none arrived
     * @throws Exception if the connection is broken
     */
    List<String> poll(Duration timeout) throws Exception;

    /**
     * Closes the connection. Must not throw.
     */
    @Override
    void close();
}

package com.anupam.listennotify.listen;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link NotificationSource} on a dedicated PostgreSQL connection opened with
 * {@link DriverManager}, so it is never taken from, or counted against, the Hikari pool.
 * Notifications are read with {@link PGConnection#getNotifications(int)}.
 *
 * @author Anupam
 */
public class PgNotificationSource implements NotificationSource {

    private static final Logger log = LoggerFactory.getLogger(PgNotificationSource.class);
    private static final Pattern CHANNEL_NAME = Pattern.compile("[a-z_][a-z0-9_]{0,62}");

    private final String url;
    private final String user;
    private final String password;
    private final String channel;
    private Connection connection;
    private PGConnection pgConnection;

    /**
     * Creates a source. Nothing is connected until {@link #open()}.
     *
     * @param url      JDBC URL
     * @param user     database user
     * @param password database password
     * @param channel  channel name, lower-case letters, digits and underscores only, because it is
     *                 concatenated into the LISTEN statement
     */
    public PgNotificationSource(String url, String user, String password, String channel) {
        if (channel == null || !CHANNEL_NAME.matcher(channel).matches()) {
            throw new IllegalArgumentException("Invalid channel name: " + channel);
        }
        this.url = url;
        this.user = user;
        this.password = password;
        this.channel = channel;
    }

    @Override
    public void open() throws SQLException {
        Properties props = new Properties();
        if (user != null) {
            props.setProperty("user", user);
        }
        if (password != null) {
            props.setProperty("password", password);
        }
        props.setProperty("ApplicationName", "listen-notify-listener");
        props.setProperty("tcpKeepAlive", "true");
        props.setProperty("connectTimeout", "10");
        connection = DriverManager.getConnection(url, props);
        try {
            connection.setAutoCommit(true);
            try (Statement stmt = connection.createStatement()) {
                stmt.execute("LISTEN " + channel);
            }
            pgConnection = connection.unwrap(PGConnection.class);
        } catch (SQLException | RuntimeException e) {
            close();
            throw e;
        }
        log.info("Listening on channel '{}'", channel);
    }

    @Override
    public List<String> poll(Duration timeout) throws SQLException {
        int millis = (int) Math.max(1, Math.min(timeout.toMillis(), Integer.MAX_VALUE));
        PGNotification[] received = pgConnection.getNotifications(millis);
        List<String> payloads = new ArrayList<>();
        if (received != null) {
            for (PGNotification n : received) {
                payloads.add(n.getParameter());
            }
        }
        return payloads;
    }

    @Override
    public void close() {
        Connection c = connection;
        connection = null;
        pgConnection = null;
        if (c != null) {
            try {
                c.close();
            } catch (SQLException e) {
                log.debug("Ignoring error while closing the listen connection", e);
            }
        }
    }
}

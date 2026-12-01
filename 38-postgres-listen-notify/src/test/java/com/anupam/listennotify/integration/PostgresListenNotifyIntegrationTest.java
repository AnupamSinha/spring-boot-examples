package com.anupam.listennotify.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.anupam.listennotify.listen.Backoff;
import com.anupam.listennotify.listen.ListenerLoop;
import com.anupam.listennotify.listen.NotificationDispatcher;
import com.anupam.listennotify.listen.NotificationPayload;
import com.anupam.listennotify.listen.PgNotificationSource;
import com.anupam.listennotify.listen.Sleeper;
import com.anupam.listennotify.model.Notification;
import com.anupam.listennotify.store.JdbcNotificationStore;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the real trigger, LISTEN and getNotifications against PostgreSQL 16. Skipped automatically
 * when Docker is unavailable.
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgresListenNotifyIntegrationTest {

    private static final String CHANNEL = "notifications_channel";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    static JdbcNotificationStore store;

    @BeforeAll
    static void applySchema() throws Exception {
        String sql = new ClassPathResource("db/schema.sql").getContentAsString(StandardCharsets.UTF_8);
        try (Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword()); Statement s = c.createStatement()) {
            s.execute(sql);
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(postgres.getJdbcUrl(),
                postgres.getUsername(), postgres.getPassword());
        store = new JdbcNotificationStore(JdbcClient.create(ds));
    }

    private PgNotificationSource newSource() {
        return new PgNotificationSource(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword(), CHANNEL);
    }

    private static List<String> pollFor(PgNotificationSource source, Duration max) throws Exception {
        long deadline = System.nanoTime() + max.toNanos();
        List<String> out = new ArrayList<>();
        while (out.isEmpty() && System.nanoTime() < deadline) {
            out.addAll(source.poll(Duration.ofMillis(500)));
        }
        return out;
    }

    @Test
    void triggerSendsIdOnlyPayloadReceivedByListenConnection() throws Exception {
        try (PgNotificationSource source = newSource()) {
            source.open();
            Notification saved = store.insert("user-42", "New message", "x".repeat(20_000));

            List<String> payloads = pollFor(source, Duration.ofSeconds(10));

            assertThat(payloads).hasSize(1);
            assertThat(NotificationPayload.parseId(payloads.get(0))).isEqualTo(saved.id());
            assertThat(payloads.get(0)).doesNotContain("New message");
            assertThat(store.findById(saved.id())).get().extracting(Notification::title)
                    .isEqualTo("New message");
        }
    }

    @Test
    void rolledBackInsertSendsNothing() throws Exception {
        try (PgNotificationSource source = newSource()) {
            source.open();
            try (Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                    postgres.getPassword())) {
                c.setAutoCommit(false);
                try (Statement s = c.createStatement()) {
                    s.execute("INSERT INTO notifications (user_id, title) VALUES ('u', 'rolled back')");
                }
                c.rollback();
            }
            assertThat(pollFor(source, Duration.ofSeconds(2))).isEmpty();
        }
    }

    @Test
    void catchUpDeliversRowsInsertedWhileNobodyWasListening() {
        List<Long> delivered = new CopyOnWriteArrayList<>();
        NotificationDispatcher dispatcher = new NotificationDispatcher(store, n -> delivered.add(n.id()), 100, 2);
        dispatcher.catchUp();
        Notification a = store.insert("u", "gap-1", null);
        Notification b = store.insert("u", "gap-2", null);
        Notification c = store.insert("u", "gap-3", null);

        assertThat(dispatcher.catchUp()).isEqualTo(3);
        assertThat(delivered).containsExactly(a.id(), b.id(), c.id());
    }

    @Test
    void listenerLoopDeliversLiveInsertToSink() throws Exception {
        List<Long> delivered = new CopyOnWriteArrayList<>();
        NotificationDispatcher dispatcher = new NotificationDispatcher(store, n -> delivered.add(n.id()), 100, 100);
        ListenerLoop loop = new ListenerLoop(this::newSource, dispatcher,
                new Backoff(Duration.ofMillis(200), Duration.ofSeconds(2)), Sleeper.SYSTEM,
                Duration.ofMillis(200));
        Thread t = new Thread(loop, "test-pg-listen");
        t.setDaemon(true);
        t.start();
        try {
            await().atMost(Duration.ofSeconds(15)).until(loop::isListening);
            Notification saved = store.insert("user-42", "live", null);
            await().atMost(Duration.ofSeconds(10)).untilAsserted(
                    () -> assertThat(delivered).containsExactly(saved.id()));
        } finally {
            loop.stop();
            t.join(5_000);
        }
    }
}

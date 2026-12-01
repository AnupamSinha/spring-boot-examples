package com.anupam.replication.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.replication.cutover.WriteExecutor;
import com.anupam.replication.cutover.WriteGate;
import com.anupam.replication.cutover.WritePausedException;
import com.anupam.replication.routing.Database;
import com.anupam.replication.routing.DatabaseContext;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class OrderServiceTest {

    /** Records which database each insert was pinned to, the way the routing DataSource would see it. */
    static class RecordingStore implements OrderStore {
        final List<Database> insertedOn = new ArrayList<>();
        private final AtomicLong ids = new AtomicLong();

        @Override
        public long insert(long userId, long totalCents) {
            insertedOn.add(DatabaseContext.pinned().orElseThrow());
            return ids.incrementAndGet();
        }

        @Override
        public Optional<Order> find(long id) {
            return id == 1 ? Optional.of(new Order(1, 7, "NEW", 500, Instant.parse("2026-01-01T00:00:00Z")))
                    : Optional.empty();
        }

        @Override
        public long count() {
            return insertedOn.size();
        }
    }

    private final WriteGate gate = new WriteGate(Database.SOURCE);
    private final RecordingStore store = new RecordingStore();
    private final OrderService service = new OrderService(store, new WriteExecutor(gate, Duration.ofMillis(50)));

    @Test
    void writesRunOnTheActiveDatabaseAndSayWhichOne() {
        OrderService.CreatedOrder first = service.create(7, 500);

        assertThat(first.database()).isEqualTo(Database.SOURCE);
        assertThat(store.insertedOn).containsExactly(Database.SOURCE);
    }

    @Test
    void afterASwitchWritesGoToTheNewDatabase() throws Exception {
        gate.close();
        assertThat(gate.awaitDrained(Duration.ofMillis(10))).isTrue();
        gate.switchTo(Database.TARGET);
        gate.open();

        OrderService.CreatedOrder created = service.create(7, 500);

        assertThat(created.database()).isEqualTo(Database.TARGET);
        assertThat(store.insertedOn).containsExactly(Database.TARGET);
    }

    @Test
    void writesAreRejectedWithoutTouchingTheStoreWhileTheGateIsClosed() {
        gate.close();

        assertThatThrownBy(() -> service.create(7, 500)).isInstanceOf(WritePausedException.class);

        assertThat(store.insertedOn).isEmpty();
    }

    @Test
    void invalidInputNeverReachesTheGateOrTheStore() {
        assertThatThrownBy(() -> service.create(0, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(1, -1)).isInstanceOf(IllegalArgumentException.class);

        assertThat(store.insertedOn).isEmpty();
        assertThat(gate.inFlight()).isZero();
    }

    @Test
    void aFailingWriteStillReleasesItsPermit() {
        OrderService failing = new OrderService(new RecordingStore() {
            @Override
            public long insert(long userId, long totalCents) {
                throw new IllegalStateException("database error");
            }
        }, new WriteExecutor(gate, Duration.ofMillis(50)));

        assertThatThrownBy(() -> failing.create(1, 1)).isInstanceOf(IllegalStateException.class);

        assertThat(gate.inFlight()).isZero();
    }

    @Test
    void readsDoNotNeedAPermit() {
        gate.close();

        assertThat(service.find(1)).isPresent();
        assertThat(service.find(2)).isEmpty();
        assertThat(service.count()).isZero();
    }
}

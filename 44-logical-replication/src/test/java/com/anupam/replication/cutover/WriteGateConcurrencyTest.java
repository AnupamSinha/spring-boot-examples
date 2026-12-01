package com.anupam.replication.cutover;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.replication.routing.Database;
import com.anupam.replication.routing.DatabaseContext;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Many writers against a gate that is switched back and forth. The "databases" are in-memory sets. A database
 * is frozen from the moment its writes were drained until it becomes active again; any write that reaches a
 * frozen database is a violation. Writers keep going until every switch has happened, so the switches really
 * overlap with traffic.
 */
@Timeout(120)
class WriteGateConcurrencyTest {

    private static final int WRITERS = 8;
    private static final int MIN_WRITES_PER_WRITER = 1500;
    private static final int SWITCHES = 40;

    @Test
    void noWriteIsLostDuplicatedOrSentToTheWrongDatabaseWhileTheActiveDatabaseChanges() throws Exception {
        WriteGate gate = new WriteGate(Database.SOURCE);
        WriteExecutor executor = new WriteExecutor(gate, Duration.ofSeconds(30));
        Map<Database, Set<Integer>> rows = new EnumMap<>(Database.class);
        rows.put(Database.SOURCE, ConcurrentHashMap.newKeySet());
        rows.put(Database.TARGET, ConcurrentHashMap.newKeySet());
        Map<Database, AtomicBoolean> frozen = new EnumMap<>(Database.class);
        frozen.put(Database.SOURCE, new AtomicBoolean());
        frozen.put(Database.TARGET, new AtomicBoolean());
        AtomicInteger violations = new AtomicInteger();
        AtomicInteger nextId = new AtomicInteger();
        AtomicInteger switches = new AtomicInteger();
        AtomicBoolean switcherDone = new AtomicBoolean();
        Map<Integer, Database> acknowledged = new ConcurrentHashMap<>();

        ExecutorService pool = Executors.newFixedThreadPool(WRITERS + 1);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> writers = new ArrayList<>();
        for (int w = 0; w < WRITERS; w++) {
            writers.add(pool.submit(() -> {
                go.await();
                for (int i = 0; i < MIN_WRITES_PER_WRITER || !switcherDone.get(); i++) {
                    int id = nextId.incrementAndGet();
                    Database stored = executor.execute(permittedDatabase -> {
                        Database pinned = DatabaseContext.pinned().orElse(null);
                        if (pinned != permittedDatabase || frozen.get(pinned).get()) {
                            violations.incrementAndGet();
                        }
                        rows.get(pinned).add(id);
                        return pinned;
                    });
                    acknowledged.put(id, stored);
                }
                return null;
            }));
        }
        Future<?> switcher = pool.submit(() -> {
            try {
                go.await();
                for (int n = 0; n < SWITCHES; n++) {
                    gate.close();
                    try {
                        if (!gate.awaitDrained(Duration.ofSeconds(30))) {
                            violations.incrementAndGet();
                            return null;
                        }
                        Database departing = gate.active();
                        Database entering = departing.other();
                        frozen.get(departing).set(true);
                        frozen.get(entering).set(false);
                        Thread.sleep(1);
                        gate.switchTo(entering);
                        switches.incrementAndGet();
                    } finally {
                        gate.open();
                    }
                    Thread.sleep(1);
                }
                return null;
            } finally {
                switcherDone.set(true);
            }
        });

        go.countDown();
        switcher.get(100, TimeUnit.SECONDS);
        for (Future<?> writer : writers) {
            writer.get(100, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        int expected = nextId.get();
        assertThat(expected).isGreaterThanOrEqualTo(WRITERS * MIN_WRITES_PER_WRITER);
        assertThat(switches).as("the active database really changed").hasValue(SWITCHES);
        assertThat(violations).hasValue(0);
        assertThat(acknowledged).hasSize(expected);
        Set<Integer> stored = ConcurrentHashMap.newKeySet();
        stored.addAll(rows.get(Database.SOURCE));
        stored.addAll(rows.get(Database.TARGET));
        assertThat(rows.get(Database.SOURCE).size() + rows.get(Database.TARGET).size())
                .as("a row stored on both databases would be counted twice")
                .isEqualTo(expected);
        assertThat(stored).hasSize(expected);
        acknowledged.forEach((id, database) ->
                assertThat(rows.get(database)).as("write %d acknowledged for %s", id, database).contains(id));
        assertThat(gate.inFlight()).isZero();
        assertThat(gate.isOpen()).isTrue();
    }
}

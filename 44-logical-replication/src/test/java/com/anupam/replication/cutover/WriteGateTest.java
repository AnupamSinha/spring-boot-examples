package com.anupam.replication.cutover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.replication.routing.Database;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class WriteGateTest {

    @Test
    void openGateNamesTheActiveDatabaseAndCountsInFlightWrites() throws Exception {
        WriteGate gate = new WriteGate(Database.SOURCE);

        try (WritePermit permit = gate.enter(Duration.ofMillis(10))) {
            assertThat(permit.database()).isEqualTo(Database.SOURCE);
            assertThat(gate.inFlight()).isEqualTo(1);
        }

        assertThat(gate.inFlight()).isZero();
    }

    @Test
    void closingTwiceReleasesOnlyOnce() throws Exception {
        WriteGate gate = new WriteGate(Database.SOURCE);
        WritePermit first = gate.enter(Duration.ofMillis(10));
        WritePermit second = gate.enter(Duration.ofMillis(10));

        first.close();
        first.close();

        assertThat(gate.inFlight()).isEqualTo(1);
        second.close();
        assertThat(gate.inFlight()).isZero();
    }

    @Test
    void closedGateRejectsAWriteThatWaitsTooLong() {
        WriteGate gate = new WriteGate(Database.SOURCE);
        gate.close();

        assertThatThrownBy(() -> gate.enter(Duration.ofMillis(20))).isInstanceOf(WritePausedException.class);
        assertThat(gate.inFlight()).isZero();
    }

    @Test
    void waitingWriteIsAdmittedAfterTheSwitchAndGoesToTheNewDatabase() throws Exception {
        WriteGate gate = new WriteGate(Database.SOURCE);
        gate.close();
        CountDownLatch started = new CountDownLatch(1);
        AtomicReference<Database> seen = new AtomicReference<>();
        CompletableFuture<Void> writer = CompletableFuture.runAsync(() -> {
            try {
                started.countDown();
                try (WritePermit permit = gate.enter(Duration.ofSeconds(10))) {
                    seen.set(permit.database());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(50);
        assertThat(writer).isNotDone();

        assertThat(gate.awaitDrained(Duration.ofSeconds(1))).isTrue();
        gate.switchTo(Database.TARGET);
        gate.open();
        writer.get(5, TimeUnit.SECONDS);

        assertThat(seen.get()).isEqualTo(Database.TARGET);
    }

    @Test
    void switchIsRefusedWhileTheGateIsOpen() {
        WriteGate gate = new WriteGate(Database.SOURCE);

        assertThatThrownBy(() -> gate.switchTo(Database.TARGET)).isInstanceOf(IllegalStateException.class);
        assertThat(gate.active()).isEqualTo(Database.SOURCE);
    }

    @Test
    void switchIsRefusedWhileAWriteIsInFlight() throws Exception {
        WriteGate gate = new WriteGate(Database.SOURCE);
        try (WritePermit ignored = gate.enter(Duration.ofMillis(10))) {
            gate.close();

            assertThat(gate.awaitDrained(Duration.ofMillis(20))).isFalse();
            assertThatThrownBy(() -> gate.switchTo(Database.TARGET)).isInstanceOf(IllegalStateException.class);
            assertThat(gate.active()).isEqualTo(Database.SOURCE);
        }
        assertThat(gate.awaitDrained(Duration.ofMillis(20))).isTrue();
    }

    @Test
    void awaitDrainedReturnsWhenTheLastWriteFinishes() throws Exception {
        WriteGate gate = new WriteGate(Database.SOURCE);
        WritePermit permit = gate.enter(Duration.ofMillis(10));
        gate.close();
        CompletableFuture<Boolean> drained = CompletableFuture.supplyAsync(() -> {
            try {
                return gate.awaitDrained(Duration.ofSeconds(10));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        });
        Thread.sleep(50);
        assertThat(drained).isNotDone();

        permit.close();

        assertThat(drained.get(5, TimeUnit.SECONDS)).isTrue();
    }
}

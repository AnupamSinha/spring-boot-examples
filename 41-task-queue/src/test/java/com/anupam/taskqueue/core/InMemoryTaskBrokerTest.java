package com.anupam.taskqueue.core;

import com.anupam.taskqueue.memory.InMemoryTaskBroker;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the broker contract against the in-memory broker, plus the idempotency-window expiry that
 * needs a fake clock (on Redis the key expiry follows the server clock).
 *
 * @author Anupam
 */
class InMemoryTaskBrokerTest extends TaskBrokerContract {

    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);

    @Override
    protected TaskBroker createBroker(MutableClock clock) {
        return new InMemoryTaskBroker(clock, IDEMPOTENCY_TTL);
    }

    @Test
    void idempotencyKeyExpiresAfterItsWindow() {
        broker.enqueue(task("a", Priority.NORMAL, null, "key"));

        clock.advance(IDEMPOTENCY_TTL.minusSeconds(1));
        assertThat(broker.enqueue(task("b", Priority.NORMAL, null, "key")).duplicate()).isTrue();

        clock.advance(Duration.ofSeconds(1));
        assertThat(broker.enqueue(task("c", Priority.NORMAL, null, "key"))).isEqualTo(new EnqueueResult("c", false));
    }
}

package com.anupam.taskqueue.core;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rules every {@link TaskBroker} must follow. The in-memory broker runs them always; the Redis
 * broker runs the same tests against a real Redis when Docker is available.
 *
 * @author Anupam
 */
public abstract class TaskBrokerContract {

    protected static final Duration VISIBILITY = Duration.ofSeconds(30);

    protected MutableClock clock;
    protected TaskBroker broker;

    /**
     * Creates a fresh, empty broker that reads time from the given clock.
     *
     * @param clock fake clock
     * @return the broker
     */
    protected abstract TaskBroker createBroker(MutableClock clock);

    @BeforeEach
    void setUpBroker() {
        clock = new MutableClock(1_800_000_000_000L);
        broker = createBroker(clock);
    }

    protected Task task(String id, Priority priority) {
        return task(id, priority, null, null);
    }

    protected Task task(String id, Priority priority, Instant runAt, String idempotencyKey) {
        return new Task(id, "send-email", JsonNodeFactory.instance.objectNode().put("to", "a@b.c"),
                priority, 3, idempotencyKey, clock.instant(), runAt);
    }

    @Test
    void claimsInFifoOrderWithinOnePriority() {
        broker.enqueue(task("a", Priority.NORMAL));
        broker.enqueue(task("b", Priority.NORMAL));
        broker.enqueue(task("c", Priority.NORMAL));

        assertThat(broker.claim(VISIBILITY).orElseThrow().task().id()).isEqualTo("a");
        assertThat(broker.claim(VISIBILITY).orElseThrow().task().id()).isEqualTo("b");
        assertThat(broker.claim(VISIBILITY).orElseThrow().task().id()).isEqualTo("c");
        assertThat(broker.claim(VISIBILITY)).isEmpty();
    }

    @Test
    void highPriorityIsClaimedBeforeNormalBeforeLow() {
        broker.enqueue(task("low", Priority.LOW));
        broker.enqueue(task("normal", Priority.NORMAL));
        broker.enqueue(task("high", Priority.HIGH));

        assertThat(broker.claim(VISIBILITY).orElseThrow().task().id()).isEqualTo("high");
        assertThat(broker.claim(VISIBILITY).orElseThrow().task().id()).isEqualTo("normal");
        assertThat(broker.claim(VISIBILITY).orElseThrow().task().id()).isEqualTo("low");
    }

    @Test
    void claimCountsAttemptsAndMovesTaskToProcessing() {
        broker.enqueue(task("a", Priority.NORMAL));

        ClaimedTask claimed = broker.claim(VISIBILITY).orElseThrow();

        assertThat(claimed.attempts()).isEqualTo(1);
        assertThat(claimed.deadline()).isEqualTo(clock.instant().plus(VISIBILITY));
        assertThat(claimed.task().payload().get("to").asText()).isEqualTo("a@b.c");
        QueueStats stats = broker.stats();
        assertThat(stats.ready()).isZero();
        assertThat(stats.processing()).isEqualTo(1);
    }

    @Test
    void ackDeletesTheTask() {
        broker.enqueue(task("a", Priority.NORMAL));
        broker.claim(VISIBILITY);

        assertThat(broker.ack("a")).isTrue();

        assertThat(broker.stats()).isEqualTo(new QueueStats(0, 0, 0, 0, 0, 0));
        assertThat(broker.ack("a")).as("second ack finds no lease").isFalse();
    }

    @Test
    void delayedTaskIsNotClaimableUntilPromoted() {
        Instant runAt = clock.instant().plusSeconds(60);
        broker.enqueue(task("a", Priority.NORMAL, runAt, null));

        assertThat(broker.stats().delayed()).isEqualTo(1);
        assertThat(broker.claim(VISIBILITY)).isEmpty();

        clock.advance(Duration.ofSeconds(59));
        assertThat(broker.promoteDue()).isZero();

        clock.advance(Duration.ofSeconds(1));
        assertThat(broker.promoteDue()).isEqualTo(1);
        assertThat(broker.claim(VISIBILITY).orElseThrow().task().id()).isEqualTo("a");
    }

    @Test
    void promotingTwiceNeverDuplicatesATask() {
        broker.enqueue(task("a", Priority.NORMAL, clock.instant().plusSeconds(1), null));
        clock.advance(Duration.ofSeconds(2));

        int first = broker.promoteDue();
        int second = broker.promoteDue();

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        assertThat(broker.stats().normal()).isEqualTo(1);
    }

    @Test
    void promotedTasksLandInTheirOwnPriorityQueue() {
        Instant runAt = clock.instant().plusSeconds(1);
        broker.enqueue(task("low", Priority.LOW, runAt, null));
        broker.enqueue(task("high", Priority.HIGH, runAt, null));
        clock.advance(Duration.ofSeconds(1));

        assertThat(broker.promoteDue()).isEqualTo(2);

        QueueStats stats = broker.stats();
        assertThat(stats.high()).isEqualTo(1);
        assertThat(stats.low()).isEqualTo(1);
    }

    @Test
    void expiredLeaseIsReclaimedToTheFrontAndKeepsItsAttemptCount() {
        broker.enqueue(task("stuck", Priority.NORMAL));
        broker.enqueue(task("other", Priority.NORMAL));
        broker.claim(VISIBILITY); // stuck

        clock.advance(VISIBILITY.minusSeconds(1));
        assertThat(broker.reclaimExpired()).isEmpty();

        clock.advance(Duration.ofSeconds(1));
        assertThat(broker.reclaimExpired()).containsExactly("stuck");
        assertThat(broker.stats().processing()).isZero();

        ClaimedTask again = broker.claim(VISIBILITY).orElseThrow();
        assertThat(again.task().id()).as("reclaimed task goes before 'other'").isEqualTo("stuck");
        assertThat(again.attempts()).isEqualTo(2);
    }

    @Test
    void ackAfterReclaimIsRejected() {
        broker.enqueue(task("a", Priority.NORMAL));
        broker.claim(VISIBILITY);
        clock.advance(VISIBILITY);
        broker.reclaimExpired();

        assertThat(broker.ack("a")).isFalse();
        assertThat(broker.stats().normal()).as("task is still queued").isEqualTo(1);
    }

    @Test
    void retryLaterMovesTheTaskToTheDelayedSet() {
        broker.enqueue(task("a", Priority.NORMAL));
        broker.claim(VISIBILITY);

        assertThat(broker.retryLater("a", clock.instant().plusSeconds(10))).isTrue();

        QueueStats stats = broker.stats();
        assertThat(stats.processing()).isZero();
        assertThat(stats.delayed()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(10));
        broker.promoteDue();
        assertThat(broker.claim(VISIBILITY).orElseThrow().attempts()).isEqualTo(2);
    }

    @Test
    void deadLetterStoresReasonAndAttemptsAndCanBeRequeued() {
        Task t = task("a", Priority.HIGH);
        broker.enqueue(t);
        ClaimedTask claimed = broker.claim(VISIBILITY).orElseThrow();

        assertThat(broker.deadLetter(claimed.task(), 3, "boom")).isTrue();

        assertThat(broker.stats().deadLetter()).isEqualTo(1);
        assertThat(broker.stats().processing()).isZero();
        List<DeadLetter> letters = broker.deadLetters(10);
        assertThat(letters).hasSize(1);
        assertThat(letters.get(0).task().id()).isEqualTo("a");
        assertThat(letters.get(0).attempts()).isEqualTo(3);
        assertThat(letters.get(0).reason()).isEqualTo("boom");
        assertThat(letters.get(0).failedAt()).isEqualTo(clock.instant());

        assertThat(broker.requeueDeadLetter("a")).isTrue();
        assertThat(broker.requeueDeadLetter("a")).as("already requeued").isFalse();
        assertThat(broker.stats().deadLetter()).isZero();
        Optional<ClaimedTask> again = broker.claim(VISIBILITY);
        assertThat(again).isPresent();
        assertThat(again.get().task().priority()).isEqualTo(Priority.HIGH);
        assertThat(again.get().attempts()).as("attempt counter restarts").isEqualTo(1);
    }

    @Test
    void deadLettersAreListedNewestFirstAndLimited() {
        for (String id : List.of("a", "b", "c")) {
            broker.enqueue(task(id, Priority.NORMAL));
            ClaimedTask c = broker.claim(VISIBILITY).orElseThrow();
            clock.advance(Duration.ofSeconds(1));
            broker.deadLetter(c.task(), 1, "r-" + id);
        }

        assertThat(broker.deadLetters(10)).extracting(d -> d.task().id()).containsExactly("c", "b", "a");
        assertThat(broker.deadLetters(2)).extracting(d -> d.task().id()).containsExactly("c", "b");
    }

    @Test
    void duplicateIdempotencyKeyIsNotEnqueuedTwice() {
        EnqueueResult first = broker.enqueue(task("a", Priority.NORMAL, null, "key-1"));
        EnqueueResult second = broker.enqueue(task("b", Priority.NORMAL, null, "key-1"));
        EnqueueResult other = broker.enqueue(task("c", Priority.NORMAL, null, "key-2"));

        assertThat(first).isEqualTo(new EnqueueResult("a", false));
        assertThat(second).isEqualTo(new EnqueueResult("a", true));
        assertThat(other).isEqualTo(new EnqueueResult("c", false));
        assertThat(broker.stats().normal()).isEqualTo(2);
    }

    @Test
    void tasksWithoutKeysAreNeverDeduplicated() {
        broker.enqueue(task("a", Priority.NORMAL));
        broker.enqueue(task("b", Priority.NORMAL));

        assertThat(broker.stats().normal()).isEqualTo(2);
    }

    @Test
    void emptyBrokerClaimsNothing() {
        assertThat(broker.claim(VISIBILITY)).isEmpty();
        assertThat(broker.promoteDue()).isZero();
        assertThat(broker.reclaimExpired()).isEmpty();
        assertThat(broker.deadLetters(5)).isEmpty();
        assertThat(broker.requeueDeadLetter("nope")).isFalse();
    }
}

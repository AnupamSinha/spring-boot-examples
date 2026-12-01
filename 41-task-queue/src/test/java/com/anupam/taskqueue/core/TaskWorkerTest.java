package com.anupam.taskqueue.core;

import com.anupam.taskqueue.core.TaskWorker.Outcome;
import com.anupam.taskqueue.memory.InMemoryTaskBroker;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Retry schedule, dead-lettering, reaper and unknown-type handling, driven by a fake clock.
 */
class TaskWorkerTest {

    record Job(String name) { }

    /** Handler whose behaviour the test sets. */
    static class ScriptedHandler implements TaskHandler<Job> {
        final List<TaskContext> calls = new ArrayList<>();
        final AtomicReference<Exception> failure = new AtomicReference<>();

        @Override
        public String type() {
            return "job";
        }

        @Override
        public Class<Job> payloadType() {
            return Job.class;
        }

        @Override
        public void handle(Job payload, TaskContext context) throws Exception {
            calls.add(context);
            Exception e = failure.get();
            if (e != null) {
                throw e;
            }
        }
    }

    private static final Duration VISIBILITY = Duration.ofSeconds(30);

    private MutableClock clock;
    private InMemoryTaskBroker broker;
    private ScriptedHandler handler;
    private TaskWorker worker;
    private TaskProducer producer;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(1_800_000_000_000L);
        broker = new InMemoryTaskBroker(clock, Duration.ofHours(1));
        handler = new ScriptedHandler();
        TaskCodec codec = new TaskCodec();
        TaskRegistry registry = new TaskRegistry(List.of(handler), codec);
        RetryPolicy policy = new RetryPolicy(Duration.ofSeconds(1), Duration.ofMinutes(5), 0);
        worker = new TaskWorker(broker, registry, policy, clock, VISIBILITY, () -> 0.0);
        producer = new TaskProducer(broker, registry, codec, clock, 4);
    }

    private String enqueueJob() {
        return producer.enqueue("job", new Job("x"), EnqueueOptions.none()).taskId();
    }

    @Test
    void successfulTaskIsAcknowledged() {
        enqueueJob();

        assertThat(worker.pollOnce()).contains(Outcome.COMPLETED);

        assertThat(handler.calls).hasSize(1);
        assertThat(handler.calls.get(0).attempt()).isEqualTo(1);
        assertThat(broker.stats()).isEqualTo(new QueueStats(0, 0, 0, 0, 0, 0));
        assertThat(worker.pollOnce()).isEmpty();
    }

    @Test
    void failuresAreRetriedOnTheExponentialSchedule() {
        handler.failure.set(new IllegalStateException("down"));
        enqueueJob();

        // Attempt 1 fails: retry in 1 s.
        assertThat(worker.pollOnce()).contains(Outcome.RETRY_SCHEDULED);
        assertThat(broker.stats().delayed()).isEqualTo(1);
        clock.advance(Duration.ofMillis(999));
        assertThat(broker.promoteDue()).isZero();
        clock.advance(Duration.ofMillis(1));
        assertThat(broker.promoteDue()).isEqualTo(1);

        // Attempt 2 fails: retry in 2 s.
        assertThat(worker.pollOnce()).contains(Outcome.RETRY_SCHEDULED);
        clock.advance(Duration.ofMillis(1_999));
        assertThat(broker.promoteDue()).isZero();
        clock.advance(Duration.ofMillis(1));
        assertThat(broker.promoteDue()).isEqualTo(1);

        // Attempt 3 fails: retry in 4 s.
        assertThat(worker.pollOnce()).contains(Outcome.RETRY_SCHEDULED);
        clock.advance(Duration.ofMillis(3_999));
        assertThat(broker.promoteDue()).isZero();
        clock.advance(Duration.ofMillis(1));
        assertThat(broker.promoteDue()).isEqualTo(1);

        assertThat(handler.calls).extracting(TaskContext::attempt).containsExactly(1, 2, 3);
    }

    @Test
    void taskMovesToDeadLetterAfterMaxAttempts() {
        handler.failure.set(new IllegalStateException("always"));
        String id = producer.enqueue("job", new Job("x"), new EnqueueOptions(null, 3, null, null)).taskId();

        assertThat(worker.pollOnce()).contains(Outcome.RETRY_SCHEDULED);
        clock.advance(Duration.ofSeconds(1));
        broker.promoteDue();
        assertThat(worker.pollOnce()).contains(Outcome.RETRY_SCHEDULED);
        clock.advance(Duration.ofSeconds(2));
        broker.promoteDue();
        assertThat(worker.pollOnce()).contains(Outcome.DEAD_LETTERED);

        assertThat(handler.calls).hasSize(3);
        QueueStats stats = broker.stats();
        assertThat(stats.deadLetter()).isEqualTo(1);
        assertThat(stats.ready() + stats.processing() + stats.delayed()).isZero();
        DeadLetter letter = broker.deadLetters(10).get(0);
        assertThat(letter.task().id()).isEqualTo(id);
        assertThat(letter.attempts()).isEqualTo(3);
        assertThat(letter.reason()).contains("Retries exhausted after 3 attempts").contains("always");
    }

    @Test
    void maxAttemptsOfOneNeverRetries() {
        handler.failure.set(new IllegalStateException("once"));
        producer.enqueue("job", new Job("x"), new EnqueueOptions(null, 1, null, null));

        assertThat(worker.pollOnce()).contains(Outcome.DEAD_LETTERED);
        assertThat(handler.calls).hasSize(1);
    }

    @Test
    void permanentFailureSkipsRetries() {
        handler.failure.set(new PermanentFailureException("bad data"));
        enqueueJob();

        assertThat(worker.pollOnce()).contains(Outcome.DEAD_LETTERED);

        assertThat(handler.calls).hasSize(1);
        assertThat(broker.deadLetters(1).get(0).reason()).isEqualTo("Permanent failure: bad data");
    }

    @Test
    void unknownTaskTypeInTheQueueIsDeadLetteredWithoutRunningAnything() {
        // Bypass the producer, as a task written by another version of the app would be.
        broker.enqueue(new Task("t1", "type-removed-in-v2", JsonNodeFactory.instance.objectNode(),
                Priority.NORMAL, 3, null, clock.instant(), null));

        assertThat(worker.pollOnce()).contains(Outcome.DEAD_LETTERED);

        assertThat(handler.calls).isEmpty();
        assertThat(broker.deadLetters(1).get(0).reason()).contains("Unknown task type: type-removed-in-v2");
    }

    @Test
    void payloadThatDoesNotMatchTheHandlerClassIsDeadLettered() {
        broker.enqueue(new Task("t1", "job", JsonNodeFactory.instance.objectNode().put("nope", 1),
                Priority.NORMAL, 3, null, clock.instant(), null));

        assertThat(worker.pollOnce()).contains(Outcome.DEAD_LETTERED);

        assertThat(handler.calls).isEmpty();
        assertThat(broker.deadLetters(1).get(0).reason()).startsWith("Permanent failure: Payload does not match");
    }

    @Test
    void visibilityTimeoutReturnsAStuckTaskToTheQueue() {
        String id = enqueueJob();
        ClaimedTask claimed = worker.claim().orElseThrow(); // worker "hangs": never calls process

        clock.advance(VISIBILITY);
        assertThat(broker.reclaimExpired()).containsExactly(id);

        assertThat(worker.pollOnce()).contains(Outcome.COMPLETED);
        assertThat(handler.calls).hasSize(1);
        assertThat(handler.calls.get(0).attempt()).as("the lost claim counts").isEqualTo(2);
        assertThat(claimed.attempts()).isEqualTo(1);
    }

    @Test
    void lateWorkerCannotAckATaskThatWasReclaimed() {
        enqueueJob();
        ClaimedTask slow = worker.claim().orElseThrow();
        clock.advance(VISIBILITY);
        broker.reclaimExpired();

        // The slow worker finally finishes; its lease is gone, so nothing is deleted.
        assertThat(worker.process(slow)).isEqualTo(Outcome.ABANDONED);
        assertThat(broker.stats().normal()).isEqualTo(1);
    }

    @Test
    void taskThatKeepsLosingItsWorkerIsEventuallyDeadLettered() {
        producer.enqueue("job", new Job("x"), new EnqueueOptions(null, 2, null, null));

        for (int i = 0; i < 2; i++) {
            worker.claim().orElseThrow(); // claimed, then the JVM "dies"
            clock.advance(VISIBILITY);
            broker.reclaimExpired();
        }

        // Third claim exceeds maxAttempts = 2: not run, dead-lettered.
        assertThat(worker.pollOnce()).contains(Outcome.DEAD_LETTERED);
        assertThat(handler.calls).isEmpty();
        assertThat(broker.deadLetters(1).get(0).reason()).startsWith("Delivery limit exceeded");
    }

    @Test
    void handlerSeesAttemptNumberAndIdempotencyKey() {
        producer.enqueue("job", new Job("x"), new EnqueueOptions(null, 2, null, "key-7"));

        worker.pollOnce();

        TaskContext ctx = handler.calls.get(0);
        assertThat(ctx.idempotencyKey()).isEqualTo("key-7");
        assertThat(ctx.maxAttempts()).isEqualTo(2);
        assertThat(ctx.type()).isEqualTo("job");
    }

    @Test
    void interruptedHandlerLeavesTheLeaseForTheReaper() {
        handler.failure.set(new InterruptedException("shutdown"));
        enqueueJob();

        try {
            assertThat(worker.pollOnce()).contains(Outcome.ABANDONED);
            assertThat(broker.stats().processing()).isEqualTo(1);
        } finally {
            Thread.interrupted(); // clear the flag the worker restored
        }
    }

    @Test
    void duplicateRegistrationOfATypeFailsFast() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new TaskRegistry(List.of(handler, new ScriptedHandler()), new TaskCodec()))
                .isInstanceOf(IllegalStateException.class);
    }
}

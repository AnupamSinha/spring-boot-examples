package com.anupam.taskqueue.core;

import com.anupam.taskqueue.memory.InMemoryTaskBroker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TaskProducerTest {

    record Greeting(String name) { }

    private MutableClock clock;
    private InMemoryTaskBroker broker;
    private TaskProducer producer;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(1_800_000_000_000L);
        broker = new InMemoryTaskBroker(clock, Duration.ofHours(1));
        TaskCodec codec = new TaskCodec();
        TaskHandler<Greeting> greet = new TaskHandler<>() {
            @Override
            public String type() {
                return "greet";
            }

            @Override
            public Class<Greeting> payloadType() {
                return Greeting.class;
            }

            @Override
            public void handle(Greeting payload, TaskContext context) {
            }
        };
        producer = new TaskProducer(broker, new TaskRegistry(List.of(greet), codec), codec, clock, 3);
    }

    @Test
    void unknownTaskTypeIsRejectedAndNothingIsStored() {
        assertThatThrownBy(() -> producer.enqueue("rm-rf", Map.of("name", "x"), null))
                .isInstanceOf(UnknownTaskTypeException.class);
        assertThat(broker.stats()).isEqualTo(new QueueStats(0, 0, 0, 0, 0, 0));
    }

    @Test
    void aClassNameInThePayloadIsNotInterpretedAndIsRejectedAsUnknownProperty() {
        // A "@class" style hint must have no effect: unknown properties are rejected.
        JsonNode payload = JsonNodeFactory.instance.objectNode()
                .put("name", "x").put("@class", "java.lang.Runtime");

        assertThatThrownBy(() -> producer.enqueue("greet", payload, null))
                .isInstanceOf(InvalidTaskException.class);
        assertThat(broker.stats().ready()).isZero();
    }

    @Test
    void typeNamesAreNotInterpretedAsClassOrMethodNames() {
        assertThatThrownBy(() -> producer.enqueue("java.lang.Runtime.exec", Map.of("name", "x"), null))
                .isInstanceOf(UnknownTaskTypeException.class);
    }

    @Test
    void invalidInputsAreRejected() {
        assertThatThrownBy(() -> producer.enqueue(" ", Map.of(), null)).isInstanceOf(InvalidTaskException.class);
        assertThatThrownBy(() -> producer.enqueue("greet", null, null)).isInstanceOf(InvalidTaskException.class);
        assertThatThrownBy(() -> producer.enqueue("greet", JsonNodeFactory.instance.nullNode(), null))
                .isInstanceOf(InvalidTaskException.class);
        assertThatThrownBy(() -> producer.enqueue("greet", Map.of("name", "x"),
                new EnqueueOptions(null, 0, null, null))).isInstanceOf(InvalidTaskException.class);
        assertThatThrownBy(() -> producer.enqueue("greet", Map.of("name", "x"),
                new EnqueueOptions(null, null, Duration.ofSeconds(-1), null))).isInstanceOf(InvalidTaskException.class);
        assertThatThrownBy(() -> producer.enqueue("greet", Map.of("name", "x"),
                new EnqueueOptions(null, null, null, " "))).isInstanceOf(InvalidTaskException.class);
    }

    @Test
    void validTaskIsQueuedWithDefaults() {
        EnqueueResult result = producer.enqueue("greet", new Greeting("Ada"), null);

        assertThat(result.duplicate()).isFalse();
        ClaimedTask claimed = broker.claim(Duration.ofSeconds(10)).orElseThrow();
        assertThat(claimed.task().id()).isEqualTo(result.taskId());
        assertThat(claimed.task().priority()).isEqualTo(Priority.NORMAL);
        assertThat(claimed.task().maxAttempts()).isEqualTo(3);
        assertThat(claimed.task().payload().get("name").asText()).isEqualTo("Ada");
    }

    @Test
    void delayPutsTheTaskInTheDelayedSetUntilItIsDue() {
        producer.enqueue("greet", new Greeting("Ada"),
                new EnqueueOptions(Priority.LOW, 5, Duration.ofMinutes(30), null));

        assertThat(broker.stats().delayed()).isEqualTo(1);
        clock.advance(Duration.ofMinutes(30));
        assertThat(broker.promoteDue()).isEqualTo(1);
        ClaimedTask claimed = broker.claim(Duration.ofSeconds(10)).orElseThrow();
        assertThat(claimed.task().priority()).isEqualTo(Priority.LOW);
        assertThat(claimed.task().maxAttempts()).isEqualTo(5);
    }

    @Test
    void sameIdempotencyKeyReturnsTheFirstTaskId() {
        EnqueueOptions options = new EnqueueOptions(null, null, null, "order-42");

        EnqueueResult first = producer.enqueue("greet", new Greeting("Ada"), options);
        EnqueueResult second = producer.enqueue("greet", new Greeting("Ada"), options);

        assertThat(second.duplicate()).isTrue();
        assertThat(second.taskId()).isEqualTo(first.taskId());
        assertThat(broker.stats().normal()).isEqualTo(1);
    }
}

package com.anupam.listennotify.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.listennotify.model.Notification;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class SseHubTest {

    static class RecordingEmitter extends SseEmitter {
        final List<SseEventBuilder> sent = new ArrayList<>();

        RecordingEmitter() {
            super(0L);
        }

        @Override
        public synchronized void send(SseEventBuilder builder) {
            sent.add(builder);
        }
    }

    static class DeadEmitter extends SseEmitter {
        DeadEmitter() {
            super(0L);
        }

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            throw new IOException("Broken pipe");
        }
    }

    private static Notification note(long id, String user) {
        return new Notification(id, user, "t", null, false, Instant.now());
    }

    @Test
    void broadcastReachesOnlyTheTargetUser() {
        SseHub hub = new SseHub();
        RecordingEmitter a = new RecordingEmitter();
        RecordingEmitter b = new RecordingEmitter();
        hub.register("alice", a);
        hub.register("bob", b);

        hub.broadcast(note(1, "alice"));

        assertThat(a.sent).hasSize(1);
        assertThat(b.sent).isEmpty();
    }

    @Test
    void deadEmitterIsRemovedAndOthersStillReceive() {
        SseHub hub = new SseHub();
        DeadEmitter dead = new DeadEmitter();
        RecordingEmitter live = new RecordingEmitter();
        hub.register("alice", dead);
        hub.register("alice", live);
        assertThat(hub.subscriberCount("alice")).isEqualTo(2);

        hub.broadcast(note(1, "alice"));

        assertThat(live.sent).hasSize(1);
        assertThat(hub.subscriberCount("alice")).isEqualTo(1);
    }

    @Test
    void emitterThatFailsWithIllegalStateIsRemoved() {
        SseHub hub = new SseHub();
        SseEmitter completed = new SseEmitter(0L);
        completed.complete();
        hub.register("alice", completed);
        // sending to an emitter that already completed throws IllegalStateException
        hub.broadcast(note(1, "alice"));
        assertThat(hub.subscriberCount("alice")).isZero();
    }

    @Test
    void broadcastWithoutSubscribersIsANoOp() {
        SseHub hub = new SseHub();
        hub.broadcast(note(1, "nobody"));
        assertThat(hub.subscriberCount("nobody")).isZero();
    }

    @Test
    void subscribeRegistersAnEmitter() {
        SseHub hub = new SseHub();
        assertThat(hub.subscribe("alice")).isNotNull();
        assertThat(hub.subscriberCount("alice")).isEqualTo(1);
    }

    @Test
    void closeAllCompletesAndClearsEmitters() {
        SseHub hub = new SseHub();
        hub.subscribe("alice");
        hub.subscribe("bob");
        hub.closeAll();
        assertThat(hub.subscriberCount("alice")).isZero();
        assertThat(hub.subscriberCount("bob")).isZero();
    }
}

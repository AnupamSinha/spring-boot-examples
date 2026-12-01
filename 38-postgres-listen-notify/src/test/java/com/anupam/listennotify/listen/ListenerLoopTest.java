package com.anupam.listennotify.listen;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.listennotify.support.InMemoryNotificationStore;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListenerLoopTest {

    /** Scripted fake: each step is a List of payloads, an Exception to throw, or a Runnable to run. */
    static class ScriptedSource implements NotificationSource {
        final boolean failOnOpen;
        final Deque<Object> steps = new ArrayDeque<>();
        final Runnable onIdle;
        boolean closed;

        ScriptedSource(boolean failOnOpen, Runnable onIdle, Object... steps) {
            this.failOnOpen = failOnOpen;
            this.onIdle = onIdle;
            for (Object s : steps) {
                this.steps.add(s);
            }
        }

        @Override
        public void open() throws Exception {
            if (failOnOpen) {
                throw new IOException("connection refused");
            }
        }

        @SuppressWarnings("unchecked")
        @Override
        public List<String> poll(Duration timeout) throws Exception {
            Object step = steps.poll();
            if (step == null) {
                onIdle.run();
                return List.of();
            }
            if (step instanceof Exception e) {
                throw e;
            }
            if (step instanceof Runnable r) {
                r.run();
                return List.of();
            }
            return (List<String>) step;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private final InMemoryNotificationStore store = new InMemoryNotificationStore();
    private final List<Long> delivered = new ArrayList<>();
    private final List<Duration> sleeps = new ArrayList<>();
    private final AtomicReference<ListenerLoop> loopRef = new AtomicReference<>();
    private final Runnable stopLoop = () -> loopRef.get().stop();
    private NotificationDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new NotificationDispatcher(store, n -> delivered.add(n.id()), 100, 100);
    }

    private ListenerLoop loop(Deque<ScriptedSource> sources, Sleeper sleeper) {
        ListenerLoop l = new ListenerLoop(sources::poll, dispatcher,
                new Backoff(Duration.ofMillis(100), Duration.ofMillis(350)), sleeper, Duration.ofMillis(10));
        loopRef.set(l);
        return l;
    }

    @Test
    void retriesWithExponentialBackoffAndResetsAfterSuccess() {
        // three failed opens, then a source that opens and breaks, then another failed open,
        // then a source that opens and stops the loop
        List<ScriptedSource> all = List.of(
                new ScriptedSource(true, stopLoop),
                new ScriptedSource(true, stopLoop),
                new ScriptedSource(true, stopLoop),
                new ScriptedSource(false, stopLoop, new IOException("reset by peer")),
                new ScriptedSource(true, stopLoop),
                new ScriptedSource(false, stopLoop));
        Deque<ScriptedSource> sources = new ArrayDeque<>(all);

        loop(sources, d -> sleeps.add(d)).run();

        assertThat(sleeps).containsExactly(
                Duration.ofMillis(100), Duration.ofMillis(200), Duration.ofMillis(350),
                Duration.ofMillis(100),   // reset after source 4 opened and caught up
                Duration.ofMillis(200));  // source 5 failed: sequence continues from the reset
        assertThat(all).allMatch(s -> s.closed);
    }

    @Test
    void liveNotificationsAreDelivered() {
        dispatcher.catchUp();
        store.insert("u", "a", null);
        store.insert("u", "b", null);
        Deque<ScriptedSource> sources = new ArrayDeque<>();
        sources.add(new ScriptedSource(false, stopLoop, List.of("{\"id\":1}", "{\"id\":2}")));
        loop(sources, d -> { }).run();
        assertThat(delivered).containsExactly(1L, 2L);
    }

    @Test
    void reconnectCatchesUpRowsMissedWhileDisconnected() {
        Deque<ScriptedSource> sources = new ArrayDeque<>();
        // first source: baseline is taken at open, id 1 arrives live, then the connection drops
        sources.add(new ScriptedSource(false, stopLoop,
                (Runnable) () -> store.insert("u", "live", null),
                List.of("{\"id\":1}"),
                new IOException("server closed the connection")));
        // second source opens after a gap in which rows 2 and 3 were inserted with no listener
        sources.add(new ScriptedSource(false, stopLoop));

        loop(sources, d -> {
            store.insert("u", "missed-1", null);
            store.insert("u", "missed-2", null);
        }).run();

        assertThat(delivered).containsExactly(1L, 2L, 3L);
        assertThat(dispatcher.lastSeenId()).isEqualTo(3);
    }

    @Test
    void storeFailureForcesReconnectAndCatchUpRecoversTheRow() {
        Deque<ScriptedSource> sources = new ArrayDeque<>();
        sources.add(new ScriptedSource(false, stopLoop,
                (Runnable) () -> {
                    store.insert("u", "x", null);
                    store.failFindById = 1;
                },
                List.of("{\"id\":1}")));
        sources.add(new ScriptedSource(false, stopLoop));

        loop(sources, d -> { }).run();

        assertThat(delivered).containsExactly(1L);
    }

    @Test
    void stopEndsTheLoopAndClosesTheSource() {
        ScriptedSource source = new ScriptedSource(false, stopLoop);
        Deque<ScriptedSource> sources = new ArrayDeque<>(List.of(source));
        ListenerLoop l = loop(sources, d -> { });
        l.run();
        assertThat(source.closed).isTrue();
        assertThat(l.isListening()).isFalse();
    }

    @Test
    void interruptDuringBackoffEndsTheLoop() {
        Deque<ScriptedSource> sources = new ArrayDeque<>();
        sources.add(new ScriptedSource(true, stopLoop));
        ListenerLoop l = loop(sources, d -> {
            throw new InterruptedException();
        });
        l.run();
        assertThat(Thread.interrupted()).isTrue(); // also clears the flag for later tests
    }
}

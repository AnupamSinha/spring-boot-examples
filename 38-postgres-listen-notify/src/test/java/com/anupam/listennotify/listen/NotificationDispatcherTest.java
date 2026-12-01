package com.anupam.listennotify.listen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.listennotify.model.Notification;
import com.anupam.listennotify.support.InMemoryNotificationStore;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NotificationDispatcherTest {

    private final InMemoryNotificationStore store = new InMemoryNotificationStore();
    private final List<Long> delivered = new ArrayList<>();
    private NotificationDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new NotificationDispatcher(store, n -> delivered.add(n.id()), 100, 2);
    }

    @Test
    void firstCatchUpOnlyRecordsBaseline() {
        store.insert("u", "old1", null);
        store.insert("u", "old2", null);
        assertThat(dispatcher.catchUp()).isZero();
        assertThat(delivered).isEmpty();
        assertThat(dispatcher.lastSeenId()).isEqualTo(2);
    }

    @Test
    void catchUpDeliversRowsMissedWhileDisconnectedInPages() {
        dispatcher.catchUp();
        for (int i = 0; i < 5; i++) {
            store.insert("u", "t" + i, null);
        }
        assertThat(dispatcher.catchUp()).isEqualTo(5);
        assertThat(delivered).containsExactly(1L, 2L, 3L, 4L, 5L);
        assertThat(dispatcher.lastSeenId()).isEqualTo(5);
        assertThat(dispatcher.catchUp()).isZero();
    }

    @Test
    void livePayloadFetchesRowAndDelivers() {
        dispatcher.catchUp();
        Notification n = store.insert("u", "hello", "b");
        dispatcher.onPayload("{\"id\":" + n.id() + "}");
        assertThat(delivered).containsExactly(n.id());
    }

    @Test
    void rowSeenByLiveAndCatchUpIsDeliveredOnce() {
        dispatcher.catchUp();
        Notification n = store.insert("u", "t", null);
        dispatcher.onPayload("{\"id\":" + n.id() + "}");
        dispatcher.catchUp();
        dispatcher.onPayload("{\"id\":" + n.id() + "}");
        assertThat(delivered).containsExactly(n.id());
    }

    @Test
    void invalidPayloadAndMissingRowAreSkipped() {
        dispatcher.catchUp();
        dispatcher.onPayload("garbage");
        dispatcher.onPayload("{\"id\":999}");
        assertThat(delivered).isEmpty();
    }

    @Test
    void failingSinkDoesNotBreakDispatcher() {
        NotificationDispatcher d = new NotificationDispatcher(store, n -> {
            throw new RuntimeException("boom");
        }, 10, 10);
        d.catchUp();
        Notification n = store.insert("u", "t", null);
        d.onPayload("{\"id\":" + n.id() + "}");
        assertThat(d.lastSeenId()).isEqualTo(n.id());
    }

    @Test
    void storeFailureDoesNotAdvanceLastSeenSoCatchUpRecoversTheRow() {
        dispatcher.catchUp();
        Notification n = store.insert("u", "t", null);
        store.failFindById = 1;
        assertThatThrownBy(() -> dispatcher.onPayload("{\"id\":" + n.id() + "}"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(dispatcher.lastSeenId()).isZero();
        dispatcher.catchUp();
        assertThat(delivered).containsExactly(n.id());
    }

    @Test
    void oldIdsLeaveTheDedupWindow() {
        NotificationDispatcher d = new NotificationDispatcher(store, n -> delivered.add(n.id()), 2, 10);
        d.catchUp();
        for (int i = 0; i < 3; i++) {
            Notification n = store.insert("u", "t", null);
            d.onPayload("{\"id\":" + n.id() + "}");
        }
        delivered.clear();
        d.onPayload("{\"id\":1}");   // evicted from the window of 2, delivered again
        d.onPayload("{\"id\":3}");   // still remembered
        assertThat(delivered).containsExactly(1L);
    }
}

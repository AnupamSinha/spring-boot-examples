package com.anupam.listennotify.support;

import com.anupam.listennotify.model.Notification;
import com.anupam.listennotify.store.NotificationStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

/** In-memory fake store for unit tests. */
public class InMemoryNotificationStore implements NotificationStore {

    private final TreeMap<Long, Notification> rows = new TreeMap<>();
    private long sequence;
    /** Number of upcoming findById calls that should fail. */
    public int failFindById;

    @Override
    public synchronized Notification insert(String userId, String title, String body) {
        Notification n = new Notification(++sequence, userId, title, body, false, Instant.now());
        rows.put(n.id(), n);
        return n;
    }

    @Override
    public synchronized Optional<Notification> findById(long id) {
        if (failFindById > 0) {
            failFindById--;
            throw new IllegalStateException("store down");
        }
        return Optional.ofNullable(rows.get(id));
    }

    @Override
    public synchronized List<Notification> findAfter(long afterId, int limit) {
        List<Notification> out = new ArrayList<>();
        for (Notification n : rows.tailMap(afterId, false).values()) {
            if (out.size() == limit) {
                break;
            }
            out.add(n);
        }
        return out;
    }

    @Override
    public synchronized long maxId() {
        return rows.isEmpty() ? 0 : rows.lastKey();
    }

    @Override
    public synchronized List<Notification> findUnread(String userId) {
        return rows.values().stream().filter(n -> n.userId().equals(userId) && !n.read()).toList();
    }
}

package com.anupam.listennotify.listen;

import com.anupam.listennotify.model.Notification;
import com.anupam.listennotify.store.NotificationStore;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns notification payloads into delivered rows. For each payload it parses the id, fetches the
 * current row, and passes it to the sink. It also tracks the highest id delivered so that after a
 * reconnect {@link #catchUp()} can deliver rows whose notifications were missed while disconnected.
 *
 * <p>Ids already delivered are remembered (bounded) so a row seen by both catch-up and a live
 * notification is delivered once. If a store call fails, the exception propagates and the last-seen
 * id is not advanced, so the next catch-up will deliver the row.
 *
 * <p>Limitation: ids come from a sequence and can commit out of order. Catch-up uses
 * {@code id > lastSeen}, so a lower id that commits after a higher one, during a disconnect, can be
 * skipped by catch-up. Live notifications are not affected.
 *
 * @author Anupam
 */
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final NotificationStore store;
    private final Consumer<Notification> sink;
    private final int recentCapacity;
    private final int batchSize;
    private final Set<Long> recent = new LinkedHashSet<>();
    private long lastSeenId = -1;

    /**
     * Creates a dispatcher.
     *
     * @param store          source of rows
     * @param sink           receives each delivered row; exceptions it throws are logged and ignored
     * @param recentCapacity how many delivered ids to remember for de-duplication
     * @param batchSize      page size used by catch-up
     */
    public NotificationDispatcher(NotificationStore store, Consumer<Notification> sink,
                                  int recentCapacity, int batchSize) {
        this.store = store;
        this.sink = sink;
        this.recentCapacity = Math.max(1, recentCapacity);
        this.batchSize = Math.max(1, batchSize);
    }

    /**
     * Handles one live notification payload. Invalid payloads and rows that no longer exist are
     * logged and skipped.
     *
     * @param payload raw NOTIFY payload
     */
    public synchronized void onPayload(String payload) {
        long id;
        try {
            id = NotificationPayload.parseId(payload);
        } catch (InvalidPayloadException e) {
            log.warn("Ignoring invalid notification payload: {}", e.getMessage());
            return;
        }
        if (recent.contains(id)) {
            return;
        }
        Optional<Notification> row = store.findById(id);
        if (row.isEmpty()) {
            log.warn("Notification id={} not found (deleted?)", id);
            return;
        }
        deliver(row.get());
    }

    /**
     * Delivers rows newer than the last one seen. On the first call there is no last-seen id yet, so
     * it only records the current maximum id and delivers nothing (history is not replayed).
     *
     * @return number of rows delivered
     */
    public synchronized int catchUp() {
        if (lastSeenId < 0) {
            lastSeenId = store.maxId();
            return 0;
        }
        int delivered = 0;
        while (true) {
            List<Notification> page = store.findAfter(lastSeenId, batchSize);
            for (Notification n : page) {
                if (deliver(n)) {
                    delivered++;
                }
            }
            if (page.size() < batchSize) {
                return delivered;
            }
        }
    }

    /**
     * Returns the highest id delivered or recorded so far.
     *
     * @return last seen id, or -1 before the first catch-up
     */
    public synchronized long lastSeenId() {
        return lastSeenId;
    }

    private boolean deliver(Notification n) {
        lastSeenId = Math.max(lastSeenId, n.id());
        if (!recent.add(n.id())) {
            return false;
        }
        if (recent.size() > recentCapacity) {
            Iterator<Long> oldest = recent.iterator();
            oldest.next();
            oldest.remove();
        }
        try {
            sink.accept(n);
        } catch (RuntimeException e) {
            log.warn("Sink failed for notification id={}", n.id(), e);
        }
        return true;
    }
}

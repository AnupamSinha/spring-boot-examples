package com.anupam.taskqueue.memory;

import com.anupam.taskqueue.core.ClaimedTask;
import com.anupam.taskqueue.core.DeadLetter;
import com.anupam.taskqueue.core.EnqueueResult;
import com.anupam.taskqueue.core.QueueStats;
import com.anupam.taskqueue.core.Task;
import com.anupam.taskqueue.core.TaskBroker;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * {@link TaskBroker} that keeps everything in this JVM. It follows the same rules as the Redis
 * broker (priority order, leases, FIFO within a priority, reclaimed tasks go to the front) and is
 * driven by an injected {@link Clock}, so tests can move time without sleeping. All methods are
 * synchronized.
 *
 * @author Anupam
 */
public class InMemoryTaskBroker implements TaskBroker {

    private record DelayedEntry(long runAtMs, String id) { }

    private record IdempotencyEntry(String taskId, long expiresAtMs) { }

    private final Clock clock;
    private final Duration idempotencyTtl;

    private final Map<String, Task> tasks = new HashMap<>();
    private final Map<String, Integer> attempts = new HashMap<>();
    // Index 0..2 = HIGH, NORMAL, LOW. addFirst = LPUSH, pollLast = pop from the right.
    private final List<Deque<String>> ready = List.of(new ArrayDeque<>(), new ArrayDeque<>(), new ArrayDeque<>());
    private final TreeSet<DelayedEntry> delayed = new TreeSet<>(
            Comparator.comparingLong(DelayedEntry::runAtMs).thenComparing(DelayedEntry::id));
    private final Deque<String> processing = new ArrayDeque<>();
    private final Map<String, Long> deadlines = new HashMap<>();
    private final Map<String, IdempotencyEntry> idempotency = new HashMap<>();
    private final Map<String, DeadLetter> dead = new LinkedHashMap<>();

    /**
     * Creates an empty broker.
     *
     * @param clock          time source
     * @param idempotencyTtl how long an idempotency key suppresses duplicates
     */
    public InMemoryTaskBroker(Clock clock, Duration idempotencyTtl) {
        this.clock = clock;
        this.idempotencyTtl = idempotencyTtl;
    }

    @Override
    public synchronized EnqueueResult enqueue(Task task) {
        long now = clock.millis();
        if (task.idempotencyKey() != null) {
            IdempotencyEntry existing = idempotency.get(task.idempotencyKey());
            if (existing != null && existing.expiresAtMs() > now) {
                return new EnqueueResult(existing.taskId(), true);
            }
            idempotency.put(task.idempotencyKey(), new IdempotencyEntry(task.id(), now + idempotencyTtl.toMillis()));
        }
        tasks.put(task.id(), task);
        if (task.runAt() != null && task.runAt().toEpochMilli() > now) {
            delayed.add(new DelayedEntry(task.runAt().toEpochMilli(), task.id()));
        } else {
            ready.get(task.priority().ordinal()).addFirst(task.id());
        }
        return new EnqueueResult(task.id(), false);
    }

    @Override
    public synchronized int promoteDue() {
        long now = clock.millis();
        int promoted = 0;
        while (!delayed.isEmpty() && delayed.first().runAtMs() <= now) {
            DelayedEntry entry = delayed.pollFirst();
            Task task = tasks.get(entry.id());
            if (task != null) {
                ready.get(task.priority().ordinal()).addFirst(entry.id());
                promoted++;
            }
        }
        return promoted;
    }

    @Override
    public synchronized Optional<ClaimedTask> claim(Duration visibilityTimeout) {
        long deadline = clock.millis() + visibilityTimeout.toMillis();
        for (Deque<String> queue : ready) {
            String id = queue.pollLast();
            if (id != null) {
                processing.addFirst(id);
                int n = attempts.merge(id, 1, Integer::sum);
                deadlines.put(id, deadline);
                return Optional.of(new ClaimedTask(tasks.get(id), n, Instant.ofEpochMilli(deadline)));
            }
        }
        return Optional.empty();
    }

    @Override
    public synchronized boolean ack(String taskId) {
        if (!endLease(taskId)) {
            return false;
        }
        forget(taskId);
        return true;
    }

    @Override
    public synchronized boolean retryLater(String taskId, Instant runAt) {
        if (!endLease(taskId)) {
            return false;
        }
        delayed.add(new DelayedEntry(runAt.toEpochMilli(), taskId));
        return true;
    }

    @Override
    public synchronized boolean deadLetter(Task task, int attemptsUsed, String reason) {
        if (!endLease(task.id())) {
            return false;
        }
        forget(task.id());
        dead.put(task.id(), new DeadLetter(task, attemptsUsed, reason, clock.instant()));
        return true;
    }

    @Override
    public synchronized List<String> reclaimExpired() {
        long now = clock.millis();
        List<Map.Entry<String, Long>> expired = deadlines.entrySet().stream()
                .filter(e -> e.getValue() <= now)
                .sorted(Map.Entry.<String, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .toList();
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, Long> entry : expired) {
            String id = entry.getKey();
            deadlines.remove(id);
            processing.remove(id);
            ready.get(tasks.get(id).priority().ordinal()).addLast(id); // RPUSH: front of the line
            ids.add(id);
        }
        return ids;
    }

    @Override
    public synchronized QueueStats stats() {
        return new QueueStats(ready.get(0).size(), ready.get(1).size(), ready.get(2).size(),
                processing.size(), delayed.size(), dead.size());
    }

    @Override
    public synchronized List<DeadLetter> deadLetters(int limit) {
        Comparator<DeadLetter> oldestFirst = Comparator.comparing(DeadLetter::failedAt)
                .thenComparing(d -> d.task().id());
        return dead.values().stream()
                .sorted(oldestFirst.reversed())
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized boolean requeueDeadLetter(String taskId) {
        DeadLetter letter = dead.remove(taskId);
        if (letter == null) {
            return false;
        }
        tasks.put(taskId, letter.task());
        ready.get(letter.task().priority().ordinal()).addFirst(taskId);
        return true;
    }

    private boolean endLease(String taskId) {
        if (deadlines.remove(taskId) == null) {
            return false;
        }
        processing.remove(taskId);
        return true;
    }

    private void forget(String taskId) {
        tasks.remove(taskId);
        attempts.remove(taskId);
    }
}

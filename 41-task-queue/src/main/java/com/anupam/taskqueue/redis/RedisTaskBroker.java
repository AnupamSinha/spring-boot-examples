package com.anupam.taskqueue.redis;

import com.anupam.taskqueue.core.ClaimedTask;
import com.anupam.taskqueue.core.DeadLetter;
import com.anupam.taskqueue.core.EnqueueResult;
import com.anupam.taskqueue.core.QueueStats;
import com.anupam.taskqueue.core.Task;
import com.anupam.taskqueue.core.TaskBroker;
import com.anupam.taskqueue.core.TaskCodec;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * {@link TaskBroker} on Redis. Each state change is one Lua script, so a task is never half-moved
 * between lists. Time is read from the injected {@link Clock} and passed to the scripts, which makes
 * leases and delays testable with a fake clock. The idempotency-key expiry is the exception: it is a
 * Redis {@code PX} expiry and follows the server clock.
 *
 * <p>Requires Redis 6.2 or later ({@code LMOVE}).
 *
 * @author Anupam
 */
public class RedisTaskBroker implements TaskBroker {

    private static final int PROMOTE_BATCH = 100;

    private static final DefaultRedisScript<List> ENQUEUE = script("enqueue", List.class);
    private static final DefaultRedisScript<Long> PROMOTE = script("promote", Long.class);
    private static final DefaultRedisScript<List> CLAIM = script("claim", List.class);
    private static final DefaultRedisScript<Long> ACK = script("ack", Long.class);
    private static final DefaultRedisScript<Long> RETRY = script("retry", Long.class);
    private static final DefaultRedisScript<Long> DEAD_LETTER = script("dead_letter", Long.class);
    private static final DefaultRedisScript<Long> REQUEUE_DEAD = script("requeue_dead", Long.class);
    private static final DefaultRedisScript<List> RECLAIM = script("reclaim", List.class);

    private final StringRedisTemplate redis;
    private final TaskCodec codec;
    private final Clock clock;
    private final Duration idempotencyTtl;
    private final RedisKeys keys;

    /**
     * Creates the broker.
     *
     * @param redis          string template for the Redis that holds the queues
     * @param codec          JSON converter
     * @param clock          time source passed to the scripts
     * @param idempotencyTtl how long an idempotency key suppresses duplicates
     * @param keyPrefix      prefix for every key, for example {@code {tq}}
     */
    public RedisTaskBroker(StringRedisTemplate redis, TaskCodec codec, Clock clock, Duration idempotencyTtl,
                           String keyPrefix) {
        this.redis = redis;
        this.codec = codec;
        this.clock = clock;
        this.idempotencyTtl = idempotencyTtl;
        this.keys = new RedisKeys(keyPrefix);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> DefaultRedisScript<T> script(String name, Class<?> resultType) {
        DefaultRedisScript script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("scripts/" + name + ".lua"));
        script.setResultType(resultType);
        return script;
    }

    @Override
    @SuppressWarnings("unchecked")
    public EnqueueResult enqueue(Task task) {
        boolean hasKey = task.idempotencyKey() != null;
        List<Object> result = redis.execute(ENQUEUE,
                List.of(hasKey ? keys.idempotency(task.idempotencyKey()) : keys.idempotency(""),
                        keys.tasks(), keys.priority(), keys.delayed(),
                        keys.ready(1), keys.ready(2), keys.ready(3)),
                task.id(), codec.write(task), Integer.toString(task.priority().slot()),
                task.runAt() == null ? "" : Long.toString(task.runAt().toEpochMilli()),
                Long.toString(clock.millis()),
                hasKey ? Long.toString(idempotencyTtl.toMillis()) : "");
        return new EnqueueResult((String) result.get(1), ((Long) result.get(0)) == 0L);
    }

    @Override
    public int promoteDue() {
        int total = 0;
        long promoted;
        do {
            Long n = redis.execute(PROMOTE,
                    List.of(keys.delayed(), keys.priority(), keys.ready(1), keys.ready(2), keys.ready(3)),
                    Long.toString(clock.millis()), Integer.toString(PROMOTE_BATCH));
            promoted = n == null ? 0 : n;
            total += (int) promoted;
        } while (promoted >= PROMOTE_BATCH);
        return total;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<ClaimedTask> claim(Duration visibilityTimeout) {
        List<Object> result = redis.execute(CLAIM,
                List.of(keys.ready(1), keys.ready(2), keys.ready(3), keys.processing(), keys.deadlines(),
                        keys.attempts(), keys.tasks()),
                Long.toString(clock.millis()), Long.toString(visibilityTimeout.toMillis()));
        if (result == null || result.isEmpty()) {
            return Optional.empty();
        }
        String id = (String) result.get(0);
        String json = (String) result.get(1);
        if (json.isEmpty()) {
            // Task data is gone: drop the dangling lease rather than loop on it.
            ack(id);
            return Optional.empty();
        }
        return Optional.of(new ClaimedTask(codec.read(json, Task.class), ((Long) result.get(2)).intValue(),
                Instant.ofEpochMilli((Long) result.get(3))));
    }

    @Override
    public boolean ack(String taskId) {
        Long n = redis.execute(ACK,
                List.of(keys.processing(), keys.deadlines(), keys.tasks(), keys.priority(), keys.attempts()),
                taskId);
        return n != null && n == 1L;
    }

    @Override
    public boolean retryLater(String taskId, Instant runAt) {
        Long n = redis.execute(RETRY,
                List.of(keys.processing(), keys.deadlines(), keys.delayed()),
                taskId, Long.toString(runAt.toEpochMilli()));
        return n != null && n == 1L;
    }

    @Override
    public boolean deadLetter(Task task, int attempts, String reason) {
        Instant now = clock.instant();
        String entry = codec.write(new DeadLetter(task, attempts, reason, now));
        Long n = redis.execute(DEAD_LETTER,
                List.of(keys.processing(), keys.deadlines(), keys.tasks(), keys.priority(), keys.attempts(),
                        keys.dead(), keys.deadData()),
                task.id(), entry, Long.toString(now.toEpochMilli()));
        return n != null && n == 1L;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> reclaimExpired() {
        List<Object> ids = redis.execute(RECLAIM,
                List.of(keys.deadlines(), keys.processing(), keys.priority(),
                        keys.ready(1), keys.ready(2), keys.ready(3)),
                Long.toString(clock.millis()));
        List<String> out = new ArrayList<>();
        if (ids != null) {
            for (Object id : ids) {
                out.add((String) id);
            }
        }
        return out;
    }

    @Override
    public QueueStats stats() {
        return new QueueStats(
                size(keys.ready(1)), size(keys.ready(2)), size(keys.ready(3)),
                size(keys.processing()), zsize(keys.delayed()), zsize(keys.dead()));
    }

    @Override
    public List<DeadLetter> deadLetters(int limit) {
        Set<String> ids = redis.opsForZSet().reverseRange(keys.dead(), 0, limit - 1L);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        HashOperations<String, String, String> hash = redis.opsForHash();
        List<String> jsons = hash.multiGet(keys.deadData(), ids);
        List<DeadLetter> out = new ArrayList<>();
        for (String json : jsons) {
            if (json != null) {
                out.add(codec.read(json, DeadLetter.class));
            }
        }
        return out;
    }

    @Override
    public boolean requeueDeadLetter(String taskId) {
        HashOperations<String, String, String> hash = redis.opsForHash();
        String json = hash.get(keys.deadData(), taskId);
        if (json == null) {
            return false;
        }
        Task task = codec.read(json, DeadLetter.class).task();
        Long n = redis.execute(REQUEUE_DEAD,
                List.of(keys.dead(), keys.deadData(), keys.tasks(), keys.priority(),
                        keys.ready(1), keys.ready(2), keys.ready(3)),
                taskId, codec.write(task), Integer.toString(task.priority().slot()));
        return n != null && n == 1L;
    }

    private long size(String list) {
        Long n = redis.opsForList().size(list);
        return n == null ? 0 : n;
    }

    private long zsize(String zset) {
        Long n = redis.opsForZSet().zCard(zset);
        return n == null ? 0 : n;
    }
}

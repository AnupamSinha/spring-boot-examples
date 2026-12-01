package com.anupam.taskqueue.config;

import com.anupam.taskqueue.core.RetryPolicy;
import com.anupam.taskqueue.core.TaskBroker;
import com.anupam.taskqueue.core.TaskCodec;
import com.anupam.taskqueue.core.TaskHandler;
import com.anupam.taskqueue.core.TaskProducer;
import com.anupam.taskqueue.core.TaskRegistry;
import com.anupam.taskqueue.core.TaskWorker;
import com.anupam.taskqueue.core.TaskWorkerPool;
import com.anupam.taskqueue.memory.InMemoryTaskBroker;
import com.anupam.taskqueue.redis.RedisTaskBroker;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Wires the queue. {@code task-queue.broker} picks Redis (default) or the in-memory broker.
 *
 * @author Anupam
 */
@Configuration
@EnableConfigurationProperties(TaskQueueProperties.class)
public class TaskQueueConfig {

    /**
     * System clock; tests may supply their own {@link Clock} bean.
     *
     * @return UTC system clock
     */
    @Bean
    @ConditionalOnMissingBean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * JSON converter.
     *
     * @return the codec
     */
    @Bean
    public TaskCodec taskCodec() {
        return new TaskCodec();
    }

    /**
     * Redis-backed broker.
     *
     * @param redis string template
     * @param codec JSON converter
     * @param clock time source
     * @param props settings
     * @return the broker
     */
    @Bean
    @ConditionalOnProperty(prefix = "task-queue", name = "broker", havingValue = "redis", matchIfMissing = true)
    public TaskBroker redisTaskBroker(StringRedisTemplate redis, TaskCodec codec, Clock clock,
                                      TaskQueueProperties props) {
        return new RedisTaskBroker(redis, codec, clock, props.idempotencyTtl(), props.keyPrefix());
    }

    /**
     * In-memory broker, for running without Redis.
     *
     * @param clock time source
     * @param props settings
     * @return the broker
     */
    @Bean
    @ConditionalOnProperty(prefix = "task-queue", name = "broker", havingValue = "memory")
    public TaskBroker inMemoryTaskBroker(Clock clock, TaskQueueProperties props) {
        return new InMemoryTaskBroker(clock, props.idempotencyTtl());
    }

    /**
     * Backoff policy.
     *
     * @param props settings
     * @return the policy
     */
    @Bean
    public RetryPolicy retryPolicy(TaskQueueProperties props) {
        TaskQueueProperties.Retry retry = props.retry();
        return new RetryPolicy(retry.baseDelay(), retry.maxDelay(), retry.jitter());
    }

    /**
     * Registry of every {@link TaskHandler} bean.
     *
     * @param handlers all handler beans
     * @param codec    JSON converter
     * @return the registry
     */
    @Bean
    public TaskRegistry taskRegistry(List<TaskHandler<?>> handlers, TaskCodec codec) {
        return new TaskRegistry(handlers, codec);
    }

    /**
     * Producer used by the REST API and by application code.
     *
     * @param broker   task storage
     * @param registry known task types
     * @param codec    JSON converter
     * @param clock    time source
     * @param props    settings
     * @return the producer
     */
    @Bean
    public TaskProducer taskProducer(TaskBroker broker, TaskRegistry registry, TaskCodec codec, Clock clock,
                                     TaskQueueProperties props) {
        return new TaskProducer(broker, registry, codec, clock, props.defaultMaxAttempts());
    }

    /**
     * Worker that claims and runs one task at a time.
     *
     * @param broker   task storage
     * @param registry handlers
     * @param policy   backoff policy
     * @param clock    time source
     * @param props    settings
     * @return the worker
     */
    @Bean
    public TaskWorker taskWorker(TaskBroker broker, TaskRegistry registry, RetryPolicy policy, Clock clock,
                                 TaskQueueProperties props) {
        return new TaskWorker(broker, registry, policy, clock, props.visibilityTimeout(),
                () -> ThreadLocalRandom.current().nextDouble());
    }

    /**
     * Virtual-thread pool with bounded concurrency.
     *
     * @param worker the worker
     * @param props  settings
     * @return the pool (not started; {@link TaskQueueRunner} starts it)
     */
    @Bean
    public TaskWorkerPool taskWorkerPool(TaskWorker worker, TaskQueueProperties props) {
        return new TaskWorkerPool(worker, props.concurrency(), props.pollInterval());
    }

    /**
     * Lifecycle that starts and stops workers, promoter and reaper.
     *
     * @param pool   worker pool
     * @param broker task storage
     * @param props  settings
     * @return the runner
     */
    @Bean
    @ConditionalOnProperty(prefix = "task-queue", name = "workers-enabled", havingValue = "true",
            matchIfMissing = true)
    public TaskQueueRunner taskQueueRunner(TaskWorkerPool pool, TaskBroker broker, TaskQueueProperties props) {
        return new TaskQueueRunner(pool, broker, props);
    }
}

package com.anupam.redisstreams.config;

import com.anupam.redisstreams.core.ClaimPolicy;
import com.anupam.redisstreams.core.DemoOrderProcessor;
import com.anupam.redisstreams.core.OrderEventCodec;
import com.anupam.redisstreams.core.OrderProcessor;
import com.anupam.redisstreams.core.PendingRecovery;
import com.anupam.redisstreams.core.ProcessedStore;
import com.anupam.redisstreams.core.RetryPolicy;
import com.anupam.redisstreams.core.StreamEntry;
import com.anupam.redisstreams.core.StreamMessageHandler;
import com.anupam.redisstreams.core.StreamOps;
import com.anupam.redisstreams.redis.RedisProcessedStore;
import com.anupam.redisstreams.redis.RedisStreamOps;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer.StreamMessageListenerContainerOptions;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Duration;

/**
 * Wires the stream operations, the handler, the recovery job and the listener container.
 *
 * <p>The container is a Spring lifecycle bean: Spring starts it after the context is built and
 * stops it on shutdown, so no new entries are read once shutdown begins. Entries that were
 * read but not acknowledged stay in the pending list and are picked up by the recovery job.
 * The consumer is deliberately not removed with XGROUP DELCONSUMER on shutdown, because that
 * would discard its pending entries.
 *
 * @author Anupam
 */
@Configuration
@EnableConfigurationProperties(StreamProperties.class)
public class RedisStreamConfig {

    private static final Logger log = LoggerFactory.getLogger(RedisStreamConfig.class);

    /**
     * Stream operations backed by Redis.
     *
     * @param template string template
     * @return the operations
     */
    @Bean
    public StreamOps streamOps(StringRedisTemplate template) {
        return new RedisStreamOps(template);
    }

    /**
     * Idempotency store backed by Redis keys that expire after 24 hours.
     *
     * @param template string template
     * @return the store
     */
    @Bean
    public ProcessedStore processedStore(StringRedisTemplate template) {
        return new RedisProcessedStore(template, Duration.ofHours(24));
    }

    /**
     * Event codec.
     *
     * @param objectMapper Boot's mapper
     * @return the codec
     */
    @Bean
    public OrderEventCodec orderEventCodec(ObjectMapper objectMapper) {
        return new OrderEventCodec(objectMapper);
    }

    /**
     * Default business logic. Define your own {@link OrderProcessor} bean to replace it.
     *
     * @return the demo processor
     */
    @Bean
    @ConditionalOnMissingBean(OrderProcessor.class)
    public OrderProcessor orderProcessor() {
        return new DemoOrderProcessor();
    }

    /**
     * Message handler.
     *
     * @param ops       stream operations
     * @param codec     codec
     * @param processor business logic
     * @param processed idempotency store
     * @param props     settings
     * @return the handler
     */
    @Bean
    public StreamMessageHandler streamMessageHandler(StreamOps ops, OrderEventCodec codec, OrderProcessor processor,
                                                     ProcessedStore processed, StreamProperties props) {
        return new StreamMessageHandler(ops, codec, processor, processed, new RetryPolicy(props.maxAttempts()),
                props.key(), props.group(), props.deadLetterKey());
    }

    /**
     * Recovery job.
     *
     * @param ops     stream operations
     * @param handler handler for claimed entries
     * @param props   settings
     * @return the recovery job
     */
    @Bean
    public PendingRecovery pendingRecovery(StreamOps ops, StreamMessageHandler handler, StreamProperties props) {
        ClaimPolicy policy = new ClaimPolicy(props.claimMinIdle().toMillis(), props.recoveryBatchSize());
        return new PendingRecovery(ops, policy, handler, props.key(), props.group(), props.consumer());
    }

    /**
     * Executor for the listener container. Shutdown waits for the in-flight handler.
     * Declaring an {@code Executor} bean makes Spring Boot skip its default application task
     * executor, which this application does not use.
     *
     * @return the executor
     */
    @Bean(name = "streamListenerExecutor")
    public ThreadPoolTaskExecutor streamListenerExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setThreadNamePrefix("stream-listener-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        return executor;
    }

    /**
     * The XREADGROUP polling container. Creates the group first (tolerating BUSYGROUP), then registers
     * a subscription that does not auto-acknowledge, reads entries new to the group, and keeps
     * running after a listener error.
     *
     * @param factory  connection factory
     * @param ops      stream operations
     * @param handler  message handler
     * @param executor listener executor
     * @param props    settings
     * @return the container, started by Spring
     */
    @Bean
    public StreamMessageListenerContainer<String, MapRecord<String, String, String>> streamMessageListenerContainer(
            RedisConnectionFactory factory, StreamOps ops, StreamMessageHandler handler,
            ThreadPoolTaskExecutor executor, StreamProperties props) {

        boolean created = ops.createGroupIfAbsent(props.key(), props.group());
        log.info("Consumer group '{}' on '{}' {}", props.group(), props.key(), created ? "created" : "already exists");

        StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
                StreamMessageListenerContainerOptions.builder()
                        .batchSize(props.batchSize())
                        .pollTimeout(props.pollTimeout())
                        .executor(executor)
                        .errorHandler(t -> log.error("Stream listener error: {}", t.toString()))
                        .build();

        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                StreamMessageListenerContainer.create(factory, options);

        StreamListener<String, MapRecord<String, String, String>> listener =
                record -> handler.handle(new StreamEntry(record.getId().getValue(), record.getValue()));

        container.register(
                StreamMessageListenerContainer.StreamReadRequest
                        .builder(StreamOffset.create(props.key(), ReadOffset.lastConsumed()))
                        .consumer(Consumer.from(props.group(), props.consumer()))
                        .autoAcknowledge(false)
                        .cancelOnError(t -> false)
                        .build(),
                listener);
        return container;
    }
}

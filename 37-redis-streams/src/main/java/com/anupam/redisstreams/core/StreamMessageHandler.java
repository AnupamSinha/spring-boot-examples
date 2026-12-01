package com.anupam.redisstreams.core;

import com.anupam.redisstreams.model.OrderEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Handles one delivered entry: skip duplicates, process, acknowledge after success, and on
 * failure either leave the entry pending (retry) or move it to the dead-letter stream.
 *
 * <p>Order of effects on success: process, mark processed, XACK. A crash after processing
 * and before XACK means redelivery, which the idempotency check turns into an ack. A crash
 * between processing and marking processed can still process twice, so the processor itself
 * should tolerate that.
 *
 * <p>Dead-lettering writes the dead-letter entry first and acknowledges second. If the
 * acknowledge fails, the entry may appear in the dead-letter stream and stay pending.
 *
 * @author Anupam
 */
public class StreamMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(StreamMessageHandler.class);

    private final StreamOps ops;
    private final OrderEventCodec codec;
    private final OrderProcessor processor;
    private final ProcessedStore processedStore;
    private final RetryPolicy retryPolicy;
    private final String stream;
    private final String group;
    private final String deadLetterStream;

    /**
     * Creates the handler.
     *
     * @param ops              stream operations
     * @param codec            event codec
     * @param processor        business logic
     * @param processedStore   idempotency store
     * @param retryPolicy      retry limit
     * @param stream           source stream
     * @param group            consumer group
     * @param deadLetterStream dead-letter stream
     */
    public StreamMessageHandler(StreamOps ops, OrderEventCodec codec, OrderProcessor processor,
                                ProcessedStore processedStore, RetryPolicy retryPolicy,
                                String stream, String group, String deadLetterStream) {
        this.ops = ops;
        this.codec = codec;
        this.processor = processor;
        this.processedStore = processedStore;
        this.retryPolicy = retryPolicy;
        this.stream = stream;
        this.group = group;
        this.deadLetterStream = deadLetterStream;
    }

    /**
     * Handles one entry.
     *
     * @param entry the delivered entry
     * @return what happened to it
     */
    public HandleResult handle(StreamEntry entry) {
        OrderEvent event;
        try {
            event = codec.decode(entry);
        } catch (MalformedEventException e) {
            deadLetter(entry, e);
            return HandleResult.DEAD_LETTERED;
        }

        if (processedStore.isProcessed(event.orderId())) {
            log.info("Order {} already processed, acknowledging duplicate {}", event.orderId(), entry.id());
            ops.ack(stream, group, entry.id());
            return HandleResult.DUPLICATE;
        }

        try {
            processor.process(event);
            processedStore.markProcessed(event.orderId());
        } catch (Exception e) {
            return onFailure(entry, e);
        }

        ops.ack(stream, group, entry.id());
        log.info("Acknowledged order {} (entry {})", event.orderId(), entry.id());
        return HandleResult.PROCESSED;
    }

    private HandleResult onFailure(StreamEntry entry, Exception error) {
        long deliveries = ops.pendingEntry(stream, group, entry.id())
                .map(PendingEntry::deliveryCount)
                .orElse(1L);
        if (retryPolicy.isExhausted(deliveries)) {
            deadLetter(entry, error);
            return HandleResult.DEAD_LETTERED;
        }
        log.warn("Entry {} failed on delivery {}/{}, leaving it pending: {}",
                entry.id(), deliveries, retryPolicy.maxAttempts(), error.toString());
        return HandleResult.RETRY_LATER;
    }

    private void deadLetter(StreamEntry entry, Throwable error) {
        Map<String, String> fields = new LinkedHashMap<>(entry.fields());
        fields.put("originalStreamId", entry.id());
        fields.put("originalStream", stream);
        fields.put("error", error.getClass().getSimpleName() + ": " + error.getMessage());
        fields.put("failedAt", Instant.now().toString());
        String dlqId = ops.add(deadLetterStream, fields, null);
        ops.ack(stream, group, entry.id());
        log.error("Moved entry {} to {} as {}: {}", entry.id(), deadLetterStream, dlqId, error.toString());
    }
}

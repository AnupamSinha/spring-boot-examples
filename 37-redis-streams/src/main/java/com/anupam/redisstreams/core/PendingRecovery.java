package com.anupam.redisstreams.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * One recovery pass over the pending entries list: XPENDING to list entries, the
 * {@link ClaimPolicy} to pick idle ones, XCLAIM to take them, then the normal handler to
 * process them again.
 *
 * @author Anupam
 */
public class PendingRecovery {

    private static final Logger log = LoggerFactory.getLogger(PendingRecovery.class);

    private final StreamOps ops;
    private final ClaimPolicy claimPolicy;
    private final StreamMessageHandler handler;
    private final String stream;
    private final String group;
    private final String consumer;

    /**
     * Creates the recovery job.
     *
     * @param ops         stream operations
     * @param claimPolicy selection rule
     * @param handler     handler for claimed entries
     * @param stream      stream key
     * @param group       group name
     * @param consumer    name that takes ownership of claimed entries
     */
    public PendingRecovery(StreamOps ops, ClaimPolicy claimPolicy, StreamMessageHandler handler,
                           String stream, String group, String consumer) {
        this.ops = ops;
        this.claimPolicy = claimPolicy;
        this.handler = handler;
        this.stream = stream;
        this.group = group;
        this.consumer = consumer;
    }

    /**
     * Runs one pass.
     *
     * @return number of entries claimed and handed to the handler
     */
    public int recover() {
        List<PendingEntry> pending = ops.pendingDetails(stream, group, claimPolicy.maxBatch() * 4);
        List<String> ids = claimPolicy.select(pending);
        if (ids.isEmpty()) {
            return 0;
        }
        List<StreamEntry> claimed = ops.claim(stream, group, consumer, claimPolicy.minIdleMs(), ids);
        log.info("Claimed {} of {} candidate entries for consumer {}", claimed.size(), ids.size(), consumer);
        for (StreamEntry entry : claimed) {
            try {
                handler.handle(entry);
            } catch (RuntimeException e) {
                log.error("Recovery of entry {} failed, it stays pending: {}", entry.id(), e.toString());
            }
        }
        return claimed.size();
    }
}

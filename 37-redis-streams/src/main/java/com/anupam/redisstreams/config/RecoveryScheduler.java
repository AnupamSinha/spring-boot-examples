package com.anupam.redisstreams.config;

import com.anupam.redisstreams.core.PendingRecovery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs {@link PendingRecovery} on a fixed delay.
 *
 * @author Anupam
 */
@Component
public class RecoveryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecoveryScheduler.class);

    private final PendingRecovery recovery;

    /**
     * Creates the scheduler.
     *
     * @param recovery the recovery job
     */
    public RecoveryScheduler(PendingRecovery recovery) {
        this.recovery = recovery;
    }

    /** Runs one recovery pass; errors are logged so the schedule keeps running. */
    @Scheduled(fixedDelayString = "${app.redis.stream.recovery-interval:PT15S}")
    public void run() {
        try {
            recovery.recover();
        } catch (RuntimeException e) {
            log.error("Recovery pass failed: {}", e.toString());
        }
    }
}

package com.anupam.redisstreams.core;

/**
 * What {@link StreamMessageHandler} did with an entry.
 *
 * @author Anupam
 */
public enum HandleResult {
    /** Processed and acknowledged. */
    PROCESSED,
    /** Already processed earlier; acknowledged without processing again. */
    DUPLICATE,
    /** Failed; left pending so a later XCLAIM pass retries it. */
    RETRY_LATER,
    /** Failed for good; copied to the dead-letter stream and acknowledged. */
    DEAD_LETTERED
}

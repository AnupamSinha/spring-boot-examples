package com.anupam.redisstreams.core;

/**
 * Remembers which business keys were already processed, so a redelivered message is
 * acknowledged instead of processed twice.
 *
 * @author Anupam
 */
public interface ProcessedStore {

    /**
     * Checks whether the key was processed before.
     *
     * @param key business key, for example an order ID
     * @return {@code true} if already processed
     */
    boolean isProcessed(String key);

    /**
     * Records the key as processed.
     *
     * @param key business key
     */
    void markProcessed(String key);
}

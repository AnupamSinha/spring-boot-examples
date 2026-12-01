package com.anupam.redisstreams.core;

import com.anupam.redisstreams.model.OrderEvent;

/**
 * The business logic run for each order event. Throwing means "not processed".
 *
 * @author Anupam
 */
@FunctionalInterface
public interface OrderProcessor {

    /**
     * Processes one event.
     *
     * @param event the decoded event
     * @throws Exception if processing failed
     */
    void process(OrderEvent event) throws Exception;
}

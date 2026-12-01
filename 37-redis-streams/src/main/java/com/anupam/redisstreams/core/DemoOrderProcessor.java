package com.anupam.redisstreams.core;

import com.anupam.redisstreams.model.OrderEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Example processor: logs the order and fails for the order ID {@code POISON} so the retry and
 * dead-letter path can be seen. Replace with real business logic.
 *
 * @author Anupam
 */
public class DemoOrderProcessor implements OrderProcessor {

    private static final Logger log = LoggerFactory.getLogger(DemoOrderProcessor.class);

    @Override
    public void process(OrderEvent event) {
        if ("POISON".equals(event.orderId())) {
            throw new IllegalStateException("Poison message, it will never succeed");
        }
        log.info("Processing order {} for customer {} amount {}",
                event.orderId(), event.customerId(), event.totalAmount());
    }
}

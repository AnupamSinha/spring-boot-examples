package com.anupam.ollama.tools;

import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Tiny in-memory order store that the demo tool reads from.
 */
@Component
public class OrderRepository {

    /**
     * An order.
     *
     * @param id     order id
     * @param status current status
     */
    public record Order(long id, String status) {
    }

    private final Map<Long, Order> orders = Map.of(
            10482L, new Order(10482L, "SHIPPED"),
            10483L, new Order(10483L, "PENDING"),
            10484L, new Order(10484L, "DELIVERED"));

    /**
     * Finds an order.
     *
     * @param id the order id
     * @return the order, if present
     */
    public Optional<Order> findById(long id) {
        return Optional.ofNullable(orders.get(id));
    }
}

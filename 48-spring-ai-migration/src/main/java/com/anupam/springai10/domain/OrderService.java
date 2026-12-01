package com.anupam.springai10.domain;

import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

/**
 * In-memory order lookup used by the order tool.
 */
@Service
public class OrderService {

    private static final Pattern ORDER_ID = Pattern.compile("ORD-\\d{1,9}");

    private final Map<String, OrderView> orders = Map.of(
            "ORD-1042", new OrderView("ORD-1042", "SHIPPED", 4599, "ana@example.com"),
            "ORD-1043", new OrderView("ORD-1043", "PROCESSING", 1250, "ben@example.com"));

    /**
     * Looks up an order.
     *
     * <p>The ID usually comes from model output, so it is validated before use.
     *
     * @param orderId the order ID, expected to match {@code ORD-<digits>}
     * @return the order, or a view with status {@code NOT_FOUND} if no order has this ID
     * @throws IllegalArgumentException if the ID is not well formed
     */
    public OrderView lookup(String orderId) {
        if (orderId == null || !ORDER_ID.matcher(orderId).matches()) {
            throw new IllegalArgumentException("Order ID must look like ORD-1042");
        }
        return orders.getOrDefault(orderId, new OrderView(orderId, "NOT_FOUND", 0, ""));
    }
}

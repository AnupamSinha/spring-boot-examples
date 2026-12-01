package com.anupam.webhook.order;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Demo endpoints that produce webhook events. */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orders;

    /** Request body for creating an order. */
    public record CreateOrderRequest(long totalCents) {
    }

    /** Creates the controller. */
    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    /** Creates an order. */
    @PostMapping
    public Map<String, Long> create(@RequestBody CreateOrderRequest request) {
        return Map.of("id", orders.create(request.totalCents()));
    }

    /** Ships an order and enqueues the {@code order.shipped} event. */
    @PostMapping("/{id}/ship")
    public ResponseEntity<Void> ship(@PathVariable long id) {
        orders.markShipped(id);
        return ResponseEntity.accepted().build();
    }
}

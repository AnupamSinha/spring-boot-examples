package com.anupam.redisstreams.web;

import com.anupam.redisstreams.model.OrderEvent;
import com.anupam.redisstreams.model.OrderItem;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Publishes order events to the stream.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderProducer producer;

    /**
     * Creates the controller.
     *
     * @param producer the producer
     */
    public OrderController(OrderProducer producer) {
        this.producer = producer;
    }

    /**
     * Request body for publishing an order.
     *
     * @param orderId     business key, required
     * @param customerId  customer identifier
     * @param totalAmount order total
     * @param items       order lines
     */
    public record CreateOrderRequest(String orderId, String customerId, BigDecimal totalAmount, List<OrderItem> items) {
    }

    /**
     * Publishes an order event. The response means the entry was appended, not that it was processed.
     *
     * @param request the order
     * @return the stream entry ID and order ID
     */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, String> createOrder(@RequestBody CreateOrderRequest request) {
        if (request.orderId() == null || request.orderId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "orderId is required");
        }
        OrderEvent event = new OrderEvent(request.orderId(), request.customerId(), request.totalAmount(),
                request.items() == null ? List.of() : request.items(), "CREATED", Instant.now());
        return Map.of("streamId", producer.publish(event), "orderId", event.orderId());
    }
}

package com.anupam.replication.orders;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sample workload for the cutover: writes pass through the write gate, reads follow the active database. */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService service;

    /**
     * Creates the controller.
     *
     * @param service order use cases
     */
    public OrderController(OrderService service) {
        this.service = service;
    }

    /**
     * Creates an order. Answers 503 with a Retry-After header while a switch holds the gate closed.
     *
     * @param request user and total
     * @return 201 with the new id and the database that took the write
     */
    @PostMapping
    public ResponseEntity<OrderService.CreatedOrder> create(@RequestBody CreateOrderRequest request) {
        return ResponseEntity.status(201).body(service.create(request.userId(), request.totalCents()));
    }

    /**
     * Reads an order from the active database.
     *
     * @param id the order id
     * @return 200 with the order, 404 if it does not exist on the active database
     */
    @GetMapping("/{id}")
    public ResponseEntity<Order> get(@PathVariable long id) {
        return service.find(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * Counts the orders on the active database.
     *
     * @return the count
     */
    @GetMapping("/count")
    public Map<String, Long> count() {
        return Map.of("count", service.count());
    }

    /**
     * Request body of {@link #create}.
     *
     * @param userId     the ordering user
     * @param totalCents the total in cents
     */
    public record CreateOrderRequest(long userId, long totalCents) {
    }
}

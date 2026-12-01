package com.anupam.webhook.order;

import com.anupam.webhook.outbox.OutboxPublisher;
import java.util.Map;
import java.util.NoSuchElementException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Minimal domain service showing the order change and the outbox event committing together. */
@Service
public class OrderService {

    private final JdbcClient jdbc;
    private final OutboxPublisher outbox;

    /** Creates the service. */
    public OrderService(JdbcClient jdbc, OutboxPublisher outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    /** Creates an order in status CREATED and returns its id. */
    public long create(long totalCents) {
        return jdbc.sql("INSERT INTO orders (status, total_cents) VALUES ('CREATED', :total) RETURNING id")
                .param("total", totalCents)
                .query(Long.class)
                .single();
    }

    /** Marks the order shipped and writes the {@code order.shipped} outbox event in the same transaction. */
    @Transactional
    public void markShipped(long orderId) {
        Long total = jdbc.sql("UPDATE orders SET status = 'SHIPPED' WHERE id = :id RETURNING total_cents")
                .param("id", orderId)
                .query(Long.class)
                .optional()
                .orElseThrow(() -> new NoSuchElementException("Order " + orderId + " not found"));
        outbox.publish("order.shipped", String.valueOf(orderId),
                Map.of("order_id", orderId, "status", "SHIPPED", "total_cents", total));
    }
}

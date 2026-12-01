package com.anupam.agent.order;

import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads and updates orders. Every method takes the user so access is always scoped to the owner. */
@Repository
public class OrderRepository {

    private final JdbcTemplate jdbc;

    /** Creates the repository. */
    public OrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Finds an order only when it belongs to the given customer. */
    public Optional<Order> findOwned(long orderId, String customerId) {
        return jdbc.query("SELECT id, customer_id, status, total_cents, created_at FROM orders "
                                + "WHERE id = ? AND customer_id = ?",
                        (rs, i) -> new Order(rs.getLong("id"), rs.getString("customer_id"),
                                rs.getString("status"), rs.getLong("total_cents"),
                                rs.getTimestamp("created_at").toLocalDateTime()),
                        orderId, customerId)
                .stream().findFirst();
    }

    /**
     * Cancels an order that is still PENDING or PAID.
     *
     * @return true when a row changed
     */
    public boolean cancel(long orderId, String customerId) {
        return jdbc.update("UPDATE orders SET status = 'CANCELLED' "
                + "WHERE id = ? AND customer_id = ? AND status IN ('PENDING', 'PAID')",
                orderId, customerId) == 1;
    }
}

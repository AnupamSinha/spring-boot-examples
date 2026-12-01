package com.anupam.jpavsjooq.jdbcclient;

import com.anupam.jpavsjooq.domain.Cursor;
import com.anupam.jpavsjooq.domain.CustomerSpend;
import com.anupam.jpavsjooq.domain.MonthlyRevenue;
import com.anupam.jpavsjooq.domain.NewOrder;
import com.anupam.jpavsjooq.domain.OrderFilter;
import com.anupam.jpavsjooq.domain.OrderItemView;
import com.anupam.jpavsjooq.domain.OrderNotFoundException;
import com.anupam.jpavsjooq.domain.OrderPage;
import com.anupam.jpavsjooq.domain.OrderRow;
import com.anupam.jpavsjooq.domain.OrderService;
import com.anupam.jpavsjooq.domain.OrderView;
import com.anupam.jpavsjooq.domain.PendingOrder;
import com.anupam.jpavsjooq.domain.Times;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link OrderService} on Spring's {@link JdbcClient}: plain SQL strings with named parameters.
 * Nothing checks the SQL before it runs, and nothing is hidden. {@code JdbcClient} has no batch
 * method, so the batch insert uses the {@link JdbcTemplate} it wraps.
 *
 * @author Anupam
 */
@Service
@Transactional(readOnly = true)
public class JdbcClientOrderService implements OrderService {

    private static final String ORDER_ROW_SELECT = """
            SELECT o.id, o.customer_id, c.email AS customer_email, o.status, o.total_cents, o.created_at
            FROM orders o
            JOIN customers c ON c.id = o.customer_id
            """;

    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;

    /**
     * Creates the service.
     *
     * @param jdbc         the fluent client
     * @param jdbcTemplate the template, needed for JDBC batching
     */
    public JdbcClientOrderService(JdbcClient jdbc, JdbcTemplate jdbcTemplate) {
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public String implementationName() {
        return "jdbc-client";
    }

    @Override
    public Optional<OrderView> findById(long id) {
        Optional<OrderView> order = jdbc.sql("""
                        SELECT o.id, o.customer_id, c.email AS customer_email, o.status, o.total_cents,
                               o.created_at, o.version
                        FROM orders o
                        JOIN customers c ON c.id = o.customer_id
                        WHERE o.id = :id
                        """)
                .param("id", id)
                .query((rs, n) -> new OrderView(rs.getLong("id"), rs.getLong("customer_id"),
                        rs.getString("customer_email"), rs.getString("status"), rs.getLong("total_cents"),
                        rs.getObject("created_at", OffsetDateTime.class), rs.getLong("version"), List.of()))
                .optional();
        return order.map(o -> new OrderView(o.id(), o.customerId(), o.customerEmail(), o.status(),
                o.totalCents(), o.createdAt(), o.version(), loadItems(id)));
    }

    @Override
    public List<CustomerSpend> topCustomers(OffsetDateTime since, int limit) {
        return jdbc.sql("""
                        SELECT c.id, c.email, SUM(o.total_cents) AS total_spent, COUNT(*) AS order_count
                        FROM customers c
                        JOIN orders o ON o.customer_id = c.id
                        WHERE o.created_at >= :since AND o.status <> :excluded
                        GROUP BY c.id, c.email
                        ORDER BY total_spent DESC, c.id ASC
                        LIMIT :limit
                        """)
                .param("since", since)
                .param("excluded", CANCELLED)
                .param("limit", limit)
                .query((rs, n) -> new CustomerSpend(rs.getLong("id"), rs.getString("email"),
                        rs.getLong("total_spent"), rs.getLong("order_count")))
                .list();
    }

    @Override
    public List<MonthlyRevenue> monthlyRevenue(OffsetDateTime from, OffsetDateTime to) {
        return jdbc.sql("""
                        SELECT month_start, revenue,
                               LAG(revenue) OVER (ORDER BY month_start) AS prev_revenue,
                               order_count
                        FROM (SELECT date_trunc('month', created_at) AS month_start,
                                     SUM(total_cents) AS revenue,
                                     COUNT(*) AS order_count
                              FROM orders
                              WHERE created_at >= :from AND created_at < :to AND status <> :excluded
                              GROUP BY date_trunc('month', created_at)) monthly
                        ORDER BY month_start
                        """)
                .param("from", from)
                .param("to", to)
                .param("excluded", CANCELLED)
                .query((rs, n) -> {
                    long previous = rs.getLong("prev_revenue");
                    // wasNull() refers to the most recent getXxx call, so it must be read right here
                    Long previousOrNull = rs.wasNull() ? null : previous;
                    return new MonthlyRevenue(rs.getObject("month_start", OffsetDateTime.class),
                            rs.getLong("revenue"), previousOrNull, rs.getLong("order_count"));
                })
                .list();
    }

    /**
     * Inserts with {@link JdbcTemplate#batchUpdate(String, java.util.Collection, int,
     * org.springframework.jdbc.core.ParameterizedPreparedStatementSetter)}, one JDBC batch per 50 rows.
     */
    @Override
    @Transactional
    public int insertOrders(List<NewOrder> newOrders) {
        int[][] counts = jdbcTemplate.batchUpdate(
                "INSERT INTO orders (customer_id, status, total_cents, created_at) VALUES (?, ?, ?, ?)",
                newOrders, 50, (ps, o) -> {
                    ps.setLong(1, o.customerId());
                    ps.setString(2, o.status());
                    ps.setLong(3, o.totalCents());
                    ps.setObject(4, o.createdAt());
                });
        int total = 0;
        for (int[] batch : counts) {
            for (int c : batch) {
                total += c == java.sql.Statement.SUCCESS_NO_INFO ? 1 : c;
            }
        }
        return total;
    }

    /**
     * Keyset pagination with a row value comparison, {@code (created_at, id) < (:at, :id)}.
     */
    @Override
    public OrderPage nextPage(Cursor after, int pageSize) {
        List<OrderRow> rows;
        if (after == null) {
            rows = jdbc.sql(ORDER_ROW_SELECT + " ORDER BY o.created_at DESC, o.id DESC LIMIT :size")
                    .param("size", pageSize)
                    .query(JdbcClientOrderService::mapRow)
                    .list();
        } else {
            rows = jdbc.sql(ORDER_ROW_SELECT
                            + " WHERE (o.created_at, o.id) < (:at, :id) ORDER BY o.created_at DESC, o.id DESC LIMIT :size")
                    .param("at", after.createdAt())
                    .param("id", after.id())
                    .param("size", pageSize)
                    .query(JdbcClientOrderService::mapRow)
                    .list();
        }
        Cursor next = rows.size() == pageSize
                ? new Cursor(rows.getLast().createdAt(), rows.getLast().id())
                : null;
        return new OrderPage(rows, next);
    }

    /**
     * Dynamic filtering by appending fixed SQL fragments. User input only ever travels as a bind
     * parameter, never as SQL text.
     */
    @Override
    public List<OrderRow> search(OrderFilter filter, int limit) {
        StringBuilder sql = new StringBuilder(ORDER_ROW_SELECT).append(" WHERE 1 = 1");
        Map<String, Object> params = new LinkedHashMap<>();
        if (filter.status() != null) {
            sql.append(" AND o.status = :status");
            params.put("status", filter.status());
        }
        if (filter.customerId() != null) {
            sql.append(" AND o.customer_id = :customerId");
            params.put("customerId", filter.customerId());
        }
        if (filter.createdFrom() != null) {
            sql.append(" AND o.created_at >= :createdFrom");
            params.put("createdFrom", filter.createdFrom());
        }
        sql.append(" ORDER BY o.created_at DESC, o.id DESC LIMIT :limit");
        params.put("limit", limit);
        return jdbc.sql(sql.toString()).params(params).query(JdbcClientOrderService::mapRow).list();
    }

    /**
     * Optimistic locking written by hand, same as the jOOQ version but as a SQL string.
     */
    @Override
    @Transactional
    public OrderView updateStatus(long id, String newStatus, long expectedVersion) {
        int updated = jdbc.sql("UPDATE orders SET status = :status, version = version + 1 "
                        + "WHERE id = :id AND version = :version")
                .param("status", newStatus)
                .param("id", id)
                .param("version", expectedVersion)
                .update();
        if (updated == 0) {
            boolean exists = jdbc.sql("SELECT COUNT(*) FROM orders WHERE id = :id")
                    .param("id", id).query(Long.class).single() > 0;
            if (!exists) {
                throw new OrderNotFoundException(id);
            }
            throw new OptimisticLockingFailureException("Order " + id + " was modified by another transaction");
        }
        return findById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Override
    public List<PendingOrder> pendingOrders() {
        return jdbc.sql("""
                        SELECT o.id, c.email, COUNT(i.id) AS item_count
                        FROM orders o
                        JOIN customers c ON c.id = o.customer_id
                        LEFT JOIN order_items i ON i.order_id = o.id
                        WHERE o.status = 'PENDING'
                        GROUP BY o.id, c.email
                        ORDER BY o.id
                        """)
                .query((rs, n) -> new PendingOrder(rs.getLong("id"), rs.getString("email"), rs.getLong("item_count")))
                .list();
    }

    private List<OrderItemView> loadItems(long orderId) {
        return jdbc.sql("SELECT id, sku, quantity, unit_price_cents FROM order_items WHERE order_id = :id ORDER BY id")
                .param("id", orderId)
                .query(OrderItemView.class)
                .list();
    }

    private static OrderRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new OrderRow(rs.getLong("id"), rs.getLong("customer_id"), rs.getString("customer_email"),
                rs.getString("status"), rs.getLong("total_cents"),
                Times.utc(rs.getObject("created_at", OffsetDateTime.class)));
    }
}

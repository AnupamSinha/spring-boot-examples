package com.anupam.jpavsjooq.seed;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads a small deterministic dataset with plain JDBC, so no persistence tool under test
 * influences its own fixtures. Ids are assigned by the database and restart from 1 on every
 * {@link #reload()}, so the same ids appear on every run.
 * <p>
 * The dataset has 12 customers and 60 orders from 2025-01-05 to mid April 2025. Orders come in
 * groups of three that share one timestamp, which is what makes keyset pagination need its
 * tiebreaker. Statuses cycle through {@code PENDING, PAID, SHIPPED, CANCELLED}, and each order
 * has one to three items whose prices add up to the order total.
 * </p>
 *
 * @author Anupam
 */
@Component
public class SampleDataLoader {

    /** Number of customers created. */
    public static final int CUSTOMERS = 12;

    /** Number of orders created. */
    public static final int ORDERS = 60;

    /** Timestamp of the first order group. */
    public static final OffsetDateTime FIRST_ORDER_AT = OffsetDateTime.of(2025, 1, 5, 10, 0, 0, 0, ZoneOffset.UTC);

    private static final String[] STATUSES = {"PENDING", "PAID", "SHIPPED", "CANCELLED"};

    private final JdbcTemplate jdbc;

    /**
     * Creates the loader.
     *
     * @param jdbc template on the application DataSource
     */
    public SampleDataLoader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Deletes all rows, restarts the identity columns and inserts the dataset again.
     */
    @Transactional
    public void reload() {
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders_batched");
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM customers");
        jdbc.execute("ALTER TABLE customers ALTER COLUMN id RESTART WITH 1");
        jdbc.execute("ALTER TABLE orders ALTER COLUMN id RESTART WITH 1");
        jdbc.execute("ALTER TABLE order_items ALTER COLUMN id RESTART WITH 1");

        for (int c = 1; c <= CUSTOMERS; c++) {
            jdbc.update("INSERT INTO customers (email, name) VALUES (?, ?)",
                    "customer%02d@example.com".formatted(c), "Customer %02d".formatted(c));
        }
        for (int i = 1; i <= ORDERS; i++) {
            insertOrder(i);
        }
    }

    /**
     * Returns the status the dataset assigns to an order.
     *
     * @param orderIndex order number, 1-based
     * @return the status
     */
    public static String statusOf(int orderIndex) {
        return STATUSES[orderIndex % STATUSES.length];
    }

    private void insertOrder(int i) {
        long customerId = (i * 7L) % CUSTOMERS + 1;
        OffsetDateTime createdAt = FIRST_ORDER_AT.plusDays(((i - 1) / 3) * 5L);
        int itemCount = i % 3 + 1;
        List<long[]> items = new ArrayList<>();
        long total = 0;
        for (int j = 1; j <= itemCount; j++) {
            long quantity = (i + j) % 4 + 1;
            long unitPrice = 500 + 125L * ((i * j) % 7);
            items.add(new long[]{(i + j) % 5, quantity, unitPrice});
            total += quantity * unitPrice;
        }
        jdbc.update("INSERT INTO orders (customer_id, status, total_cents, created_at) VALUES (?, ?, ?, ?)",
                customerId, statusOf(i), total, createdAt);
        for (long[] item : items) {
            jdbc.update("INSERT INTO order_items (order_id, sku, quantity, unit_price_cents) VALUES (?, ?, ?, ?)",
                    (long) i, "SKU-" + item[0], (int) item[1], item[2]);
        }
    }
}

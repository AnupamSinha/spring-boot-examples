package com.anupam.jpavsjooq.springdatajdbc;

import com.anupam.jpavsjooq.domain.CustomerSpend;
import com.anupam.jpavsjooq.domain.MonthlyRevenue;
import com.anupam.jpavsjooq.domain.OrderRow;
import com.anupam.jpavsjooq.domain.PendingOrder;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JDBC repository for the order row. Anything beyond CRUD is a hand-written
 * {@code @Query} with a row mapper, because Spring Data JDBC generates no joins or aggregations.
 *
 * @author Anupam
 */
public interface OrderHeaderRepository extends ListCrudRepository<OrderHeader, Long> {

    /**
     * Top customers by spend.
     *
     * @param since    inclusive lower bound on the creation time
     * @param excluded status to leave out
     * @param limit    maximum number of rows
     * @return ranked customers
     */
    @Query(value = """
            SELECT c.id, c.email, SUM(o.total_cents) AS total_spent, COUNT(*) AS order_count
            FROM customers c
            JOIN orders o ON o.customer_id = c.id
            WHERE o.created_at >= :since AND o.status <> :excluded
            GROUP BY c.id, c.email
            ORDER BY total_spent DESC, c.id ASC
            LIMIT :limit
            """, rowMapperClass = SdjRowMappers.CustomerSpendMapper.class)
    List<CustomerSpend> topCustomers(@Param("since") OffsetDateTime since,
                                     @Param("excluded") String excluded, @Param("limit") int limit);

    /**
     * Monthly revenue with a window function.
     *
     * @param from     inclusive lower bound on the creation time
     * @param to       exclusive upper bound on the creation time
     * @param excluded status to leave out
     * @return one row per month, oldest first
     */
    @Query(value = """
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
            """, rowMapperClass = SdjRowMappers.MonthlyRevenueMapper.class)
    List<MonthlyRevenue> monthlyRevenue(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to,
                                        @Param("excluded") String excluded);

    /**
     * First page of the keyset listing.
     *
     * @param size page size
     * @return newest rows first
     */
    @Query(value = """
            SELECT o.id, o.customer_id, c.email AS customer_email, o.status, o.total_cents, o.created_at
            FROM orders o JOIN customers c ON c.id = o.customer_id
            ORDER BY o.created_at DESC, o.id DESC
            LIMIT :size
            """, rowMapperClass = SdjRowMappers.OrderRowMapper.class)
    List<OrderRow> firstPage(@Param("size") int size);

    /**
     * Next page of the keyset listing, using a row value comparison.
     *
     * @param at   creation time of the last row seen
     * @param id   id of the last row seen
     * @param size page size
     * @return the following rows, newest first
     */
    @Query(value = """
            SELECT o.id, o.customer_id, c.email AS customer_email, o.status, o.total_cents, o.created_at
            FROM orders o JOIN customers c ON c.id = o.customer_id
            WHERE (o.created_at, o.id) < (:at, :id)
            ORDER BY o.created_at DESC, o.id DESC
            LIMIT :size
            """, rowMapperClass = SdjRowMappers.OrderRowMapper.class)
    List<OrderRow> pageAfter(@Param("at") OffsetDateTime at, @Param("id") long id, @Param("size") int size);

    /**
     * Pending orders with customer email and item count.
     *
     * @return one row per pending order, ordered by id
     */
    @Query(value = """
            SELECT o.id, c.email, COUNT(i.id) AS item_count
            FROM orders o
            JOIN customers c ON c.id = o.customer_id
            LEFT JOIN order_items i ON i.order_id = o.id
            WHERE o.status = 'PENDING'
            GROUP BY o.id, c.email
            ORDER BY o.id
            """, rowMapperClass = SdjRowMappers.PendingOrderMapper.class)
    List<PendingOrder> pendingOrders();
}

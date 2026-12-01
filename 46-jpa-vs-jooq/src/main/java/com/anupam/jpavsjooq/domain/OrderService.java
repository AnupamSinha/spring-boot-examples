package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * The contract implemented four times: Spring Data JPA, jOOQ, JdbcClient and Spring Data JDBC.
 * Every implementation must return equal results for equal data, which the equivalence test checks.
 * <p>
 * Revenue and spend figures exclude orders with status {@code CANCELLED}.
 * </p>
 *
 * @author Anupam
 */
public interface OrderService {

    /** Status excluded from revenue and spend reports. */
    String CANCELLED = "CANCELLED";

    /**
     * Short stable name used in URLs and test output, for example {@code jooq}.
     *
     * @return the implementation name
     */
    String implementationName();

    /**
     * Finds an order with its customer email and items.
     *
     * @param id order id
     * @return the order, or empty if there is none
     */
    Optional<OrderView> findById(long id);

    /**
     * Customers ranked by total spend (GROUP BY plus JOIN), highest first, ties broken by customer id.
     *
     * @param since only orders created at or after this instant count
     * @param limit maximum number of rows
     * @return ranked customers
     */
    List<CustomerSpend> topCustomers(OffsetDateTime since, int limit);

    /**
     * Revenue per calendar month (UTC) with the previous month's revenue from a window function.
     *
     * @param from inclusive lower bound on the order creation time
     * @param to   exclusive upper bound on the order creation time
     * @return one row per month that has orders, oldest first
     */
    List<MonthlyRevenue> monthlyRevenue(OffsetDateTime from, OffsetDateTime to);

    /**
     * Inserts many orders. Implementations differ in how many statements this takes.
     *
     * @param orders orders to insert
     * @return number of inserted rows
     */
    int insertOrders(List<NewOrder> orders);

    /**
     * Keyset pagination, newest first ({@code created_at DESC, id DESC}).
     *
     * @param after    position after which to continue, or {@code null} for the first page
     * @param pageSize page size, greater than zero
     * @return the page
     */
    OrderPage nextPage(Cursor after, int pageSize);

    /**
     * Dynamic filtering, newest first ({@code created_at DESC, id DESC}).
     *
     * @param filter optional criteria
     * @param limit  maximum number of rows
     * @return matching rows
     */
    List<OrderRow> search(OrderFilter filter, int limit);

    /**
     * Changes the status if the stored version still equals {@code expectedVersion}.
     *
     * @param id              order id
     * @param newStatus       new status
     * @param expectedVersion version the caller last read
     * @return the updated order
     * @throws OrderNotFoundException if the order does not exist
     * @throws org.springframework.dao.OptimisticLockingFailureException if the version is stale
     */
    OrderView updateStatus(long id, String newStatus, long expectedVersion);

    /**
     * Orders with status {@code PENDING}, with customer email and item count.
     *
     * @return one row per pending order, ordered by order id
     */
    List<PendingOrder> pendingOrders();
}

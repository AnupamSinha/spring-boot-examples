package com.anupam.jpavsjooq.jpa;

import com.anupam.jpavsjooq.domain.CustomerSpend;
import com.anupam.jpavsjooq.domain.OrderRow;
import com.anupam.jpavsjooq.domain.PendingOrder;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for orders. It holds the naive finder and each of the fixes from
 * the N+1 walkthrough, so they can be compared side by side.
 *
 * @author Anupam
 */
public interface JpaOrderRepository extends JpaRepository<OrderEntity, Long>, JpaSpecificationExecutor<OrderEntity> {

    /**
     * The naive finder. Returns orders only; customer and items load lazily, one query each.
     *
     * @param status order status
     * @return orders ordered by id
     */
    List<OrderEntity> findByStatusOrderById(String status);

    /**
     * Fix 1: entity graph. The customer arrives in the same SELECT, the items stay lazy.
     *
     * @param status order status
     * @return orders ordered by id, customers initialised
     */
    @EntityGraph(attributePaths = "customer")
    List<OrderEntity> findWithCustomerByStatusOrderById(String status);

    /**
     * Fix 2: JOIN FETCH for the customer and the item collection. {@code left join} keeps orders
     * that have no items; the inner join used in the blog post would drop them.
     *
     * @param status order status
     * @return orders ordered by id, customers and items initialised
     */
    @Query("""
            select distinct o from OrderEntity o
            join fetch o.customer
            left join fetch o.items
            where o.status = :status
            order by o.id
            """)
    List<OrderEntity> findWithCustomerAndItemsByStatus(@Param("status") String status);

    /**
     * Fix 4: DTO projection. One SELECT with a join and a count, no entities.
     *
     * @param status order status
     * @return one row per order, ordered by order id
     */
    @Query("""
            select new com.anupam.jpavsjooq.domain.PendingOrder(o.id, c.email, count(i))
            from OrderEntity o
            join o.customer c
            left join o.items i
            where o.status = :status
            group by o.id, c.email
            order by o.id
            """)
    List<PendingOrder> findPendingRows(@Param("status") String status);

    /**
     * Single order with customer and items in one SELECT.
     *
     * @param id order id
     * @return the order, or empty
     */
    @EntityGraph(attributePaths = {"customer", "items"})
    Optional<OrderEntity> findWithDetailsById(Long id);

    /**
     * Interface projection through a derived query.
     *
     * @return id, status and total of every order
     */
    List<OrderSummaryProjection> findAllProjectedBy();

    /**
     * Top customers by spend. This aggregation works in JPQL; only the window function needs native SQL.
     *
     * @param since    inclusive lower bound on the creation time
     * @param excluded status to leave out
     * @param page     limits the number of rows
     * @return ranked customers
     */
    @Query("""
            select new com.anupam.jpavsjooq.domain.CustomerSpend(c.id, c.email, sum(o.totalCents), count(o))
            from OrderEntity o
            join o.customer c
            where o.createdAt >= :since and o.status <> :excluded
            group by c.id, c.email
            order by sum(o.totalCents) desc, c.id asc
            """)
    List<CustomerSpend> topCustomers(@Param("since") OffsetDateTime since,
                                     @Param("excluded") String excluded, Pageable page);

    /**
     * First page of the keyset listing.
     *
     * @param page limits the number of rows
     * @return newest rows first
     */
    @Query("""
            select new com.anupam.jpavsjooq.domain.OrderRow(o.id, c.id, c.email, o.status, o.totalCents, o.createdAt)
            from OrderEntity o
            join o.customer c
            order by o.createdAt desc, o.id desc
            """)
    List<OrderRow> firstPage(Pageable page);

    /**
     * Next page of the keyset listing. The predicate is the expanded form of
     * {@code (created_at, id) < (:at, :id)}.
     *
     * @param at   creation time of the last row seen
     * @param id   id of the last row seen
     * @param page limits the number of rows
     * @return the following rows, newest first
     */
    @Query("""
            select new com.anupam.jpavsjooq.domain.OrderRow(o.id, c.id, c.email, o.status, o.totalCents, o.createdAt)
            from OrderEntity o
            join o.customer c
            where o.createdAt < :at or (o.createdAt = :at and o.id < :id)
            order by o.createdAt desc, o.id desc
            """)
    List<OrderRow> pageAfter(@Param("at") OffsetDateTime at, @Param("id") long id, Pageable page);
}

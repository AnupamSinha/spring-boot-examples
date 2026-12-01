package com.anupam.jpavsjooq.mixed;

import static com.anupam.jpavsjooq.jooq.generated.Tables.ORDERS;
import static org.jooq.impl.DSL.coalesce;
import static org.jooq.impl.DSL.count;
import static org.jooq.impl.DSL.sum;

import com.anupam.jpavsjooq.domain.OrderNotFoundException;
import com.anupam.jpavsjooq.jpa.CustomerEntity;
import com.anupam.jpavsjooq.jpa.OrderEntity;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.jooq.DSLContext;
import org.jooq.Record2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JPA for writes, jOOQ for reads, one DataSource, one transaction. Spring Boot gives jOOQ a
 * transaction-aware DataSource, and {@code JpaTransactionManager} exposes Hibernate's JDBC
 * connection to it, so both tools use the same connection inside a {@code @Transactional} method.
 * <p>
 * The three methods show what that does and does not give you. Mixing both tools inside one
 * method is where the edge cases appear; the blog post recommends one tool per use case.
 * </p>
 *
 * @author Anupam
 */
@Service
public class MixedOrderService {

    private final EntityManager entityManager;
    private final DSLContext dsl;

    /**
     * Creates the service.
     *
     * @param entityManager the shared entity manager
     * @param dsl           the jOOQ context
     */
    public MixedOrderService(EntityManager entityManager, DSLContext dsl) {
        this.entityManager = entityManager;
        this.dsl = dsl;
    }

    /**
     * Writes an order with JPA, then reads the customer's totals with jOOQ in the same
     * transaction. The totals include the new, uncommitted row. With {@code IDENTITY} ids
     * Hibernate runs the INSERT at {@code persist}, so no explicit flush is needed here.
     *
     * @param customerId owning customer id
     * @param totalCents order total in cents
     * @param createdAt  creation time
     * @return the new order id and the customer's totals as jOOQ sees them
     */
    @Transactional
    public CustomerOrderSummary placeOrderAndSummarize(long customerId, long totalCents, OffsetDateTime createdAt) {
        OrderEntity order = new OrderEntity(
                entityManager.getReference(CustomerEntity.class, customerId), "PENDING", totalCents, createdAt);
        entityManager.persist(order);

        Record2<Integer, BigDecimal> totals = dsl.select(count(), coalesce(sum(ORDERS.TOTAL_CENTS), BigDecimal.ZERO))
                .from(ORDERS)
                .where(ORDERS.CUSTOMER_ID.eq(customerId))
                .fetchOne();
        return new CustomerOrderSummary(order.getId(), totals.value1(), totals.value2().longValue());
    }

    /**
     * Cancels an order with JPA, then counts cancelled orders with jOOQ. Hibernate delays the
     * UPDATE until flush and does not flush before a jOOQ query, so without
     * {@code flushFirst} the count misses the change.
     *
     * @param orderId    order to cancel
     * @param flushFirst whether to flush Hibernate before the jOOQ read
     * @return number of cancelled orders as jOOQ sees them
     */
    @Transactional
    public long cancelAndCount(long orderId, boolean flushFirst) {
        OrderEntity order = entityManager.find(OrderEntity.class, orderId);
        if (order == null) {
            throw new OrderNotFoundException(orderId);
        }
        order.setStatus("CANCELLED");
        if (flushFirst) {
            entityManager.flush();
        }
        return dsl.fetchCount(ORDERS, ORDERS.STATUS.eq("CANCELLED"));
    }

    /**
     * Loads an entity with JPA, changes its row with jOOQ, then reads the status through JPA.
     * The persistence context keeps the old value unless the entity is refreshed.
     *
     * @param orderId   order to change
     * @param newStatus status to write with jOOQ
     * @param refresh   whether to refresh the managed entity after the jOOQ update
     * @return the status the managed entity reports
     */
    @Transactional
    public String statusSeenByJpaAfterJooqUpdate(long orderId, String newStatus, boolean refresh) {
        OrderEntity order = entityManager.find(OrderEntity.class, orderId);
        if (order == null) {
            throw new OrderNotFoundException(orderId);
        }
        dsl.update(ORDERS).set(ORDERS.STATUS, newStatus).where(ORDERS.ID.eq(orderId)).execute();
        if (refresh) {
            entityManager.refresh(order);
        }
        return order.getStatus();
    }
}

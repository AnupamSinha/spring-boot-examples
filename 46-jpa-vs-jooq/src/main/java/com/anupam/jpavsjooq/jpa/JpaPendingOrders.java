package com.anupam.jpavsjooq.jpa;

import com.anupam.jpavsjooq.domain.PendingOrder;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.hibernate.Session;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The N+1 walkthrough as code: one use case ("pending orders with customer email and item count")
 * implemented the naive way and with each fix. The N+1 test counts the SQL statements of each.
 *
 * @author Anupam
 */
@Component
public class JpaPendingOrders {

    /** Status used by the walkthrough. */
    public static final String PENDING = "PENDING";

    private static final int BATCH_FETCH_SIZE = 50;

    private final JpaOrderRepository orders;
    private final EntityManager entityManager;

    /**
     * Creates the component.
     *
     * @param orders        the order repository
     * @param entityManager the shared entity manager
     */
    public JpaPendingOrders(JpaOrderRepository orders, EntityManager entityManager) {
        this.orders = orders;
        this.entityManager = entityManager;
    }

    /**
     * Naive version: loads orders, then touches two lazy associations per order. Issues one
     * statement for the orders, one per distinct customer and one per order for its items.
     *
     * @return pending orders
     */
    @Transactional(readOnly = true)
    public List<PendingOrder> naive() {
        return toRows(orders.findByStatusOrderById(PENDING));
    }

    /**
     * Fix 1 alone: the entity graph removes the customer queries, but the item collections are
     * still lazy, so the per-order item queries remain.
     *
     * @return pending orders
     */
    @Transactional(readOnly = true)
    public List<PendingOrder> entityGraphOnly() {
        return toRows(orders.findWithCustomerByStatusOrderById(PENDING));
    }

    /**
     * Fix 2: JOIN FETCH of customer and items. One statement.
     *
     * @return pending orders
     */
    @Transactional(readOnly = true)
    public List<PendingOrder> joinFetch() {
        return toRows(orders.findWithCustomerAndItemsByStatus(PENDING));
    }

    /**
     * Fix 3: batch fetching, set for this session only. Lazy associations of up to 50 parents are
     * loaded per statement. (The blog post sets this globally with {@code default_batch_fetch_size}.)
     *
     * @return pending orders
     */
    @Transactional(readOnly = true)
    public List<PendingOrder> batchFetch() {
        entityManager.unwrap(Session.class).setFetchBatchSize(BATCH_FETCH_SIZE);
        return toRows(orders.findByStatusOrderById(PENDING));
    }

    /**
     * Fix 4: DTO projection. One statement, no entities.
     *
     * @return pending orders
     */
    @Transactional(readOnly = true)
    public List<PendingOrder> projection() {
        return orders.findPendingRows(PENDING);
    }

    private static List<PendingOrder> toRows(List<OrderEntity> entities) {
        return entities.stream()
                .map(o -> new PendingOrder(
                        o.getId(),
                        o.getCustomer().getEmail(),
                        o.getItems().size()))
                .toList();
    }
}

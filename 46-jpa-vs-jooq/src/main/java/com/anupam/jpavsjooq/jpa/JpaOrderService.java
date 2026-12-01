package com.anupam.jpavsjooq.jpa;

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
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link OrderService} on Spring Data JPA and Hibernate. Reads use fetch joins and DTO
 * projections so the lazy associations never fire; the monthly revenue report is a native query
 * because JPQL has no window functions.
 *
 * @author Anupam
 */
@Service
@Transactional(readOnly = true)
public class JpaOrderService implements OrderService {

    private final JpaOrderRepository orders;
    private final JpaBatchWriter batchWriter;
    private final EntityManager entityManager;

    /**
     * Creates the service.
     *
     * @param orders        the order repository
     * @param batchWriter   the IDENTITY insert path
     * @param entityManager the shared entity manager
     */
    public JpaOrderService(JpaOrderRepository orders, JpaBatchWriter batchWriter, EntityManager entityManager) {
        this.orders = orders;
        this.batchWriter = batchWriter;
        this.entityManager = entityManager;
    }

    @Override
    public String implementationName() {
        return "jpa";
    }

    @Override
    public Optional<OrderView> findById(long id) {
        return orders.findWithDetailsById(id).map(JpaOrderService::toView);
    }

    @Override
    public List<CustomerSpend> topCustomers(OffsetDateTime since, int limit) {
        return orders.topCustomers(since, CANCELLED, PageRequest.of(0, limit));
    }

    @Override
    public List<MonthlyRevenue> monthlyRevenue(OffsetDateTime from, OffsetDateTime to) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        select month_start, revenue,
                               lag(revenue) over (order by month_start) as prev_revenue,
                               order_count
                        from (select date_trunc('month', created_at) as month_start,
                                     sum(total_cents) as revenue,
                                     count(*) as order_count
                              from orders
                              where created_at >= :from and created_at < :to and status <> :excluded
                              group by date_trunc('month', created_at)) monthly
                        order by month_start
                        """)
                .setParameter("from", from)
                .setParameter("to", to)
                .setParameter("excluded", CANCELLED)
                .getResultList();
        return rows.stream()
                .map(r -> new MonthlyRevenue(
                        Times.fromDriver(r[0]),
                        ((Number) r[1]).longValue(),
                        r[2] == null ? null : ((Number) r[2]).longValue(),
                        ((Number) r[3]).longValue()))
                .toList();
    }

    /**
     * Inserts with an IDENTITY id, so Hibernate sends one INSERT per row. See
     * {@link JpaBatchWriter#insertWithSequence(List)} for the batched alternative.
     */
    @Override
    @Transactional
    public int insertOrders(List<NewOrder> newOrders) {
        return batchWriter.insertWithIdentity(newOrders);
    }

    @Override
    public OrderPage nextPage(Cursor after, int pageSize) {
        PageRequest page = PageRequest.of(0, pageSize);
        List<OrderRow> rows = after == null
                ? orders.firstPage(page)
                : orders.pageAfter(after.createdAt(), after.id(), page);
        Cursor next = rows.size() == pageSize
                ? new Cursor(rows.getLast().createdAt(), rows.getLast().id())
                : null;
        return new OrderPage(rows, next);
    }

    /**
     * Dynamic filtering with a {@link Specification}. The customer is fetched in the same SELECT.
     * Field names are strings, so a typo fails at runtime, not at compile time.
     */
    @Override
    public List<OrderRow> search(OrderFilter filter, int limit) {
        Specification<OrderEntity> spec = fetchCustomer()
                .and(hasStatus(filter.status()))
                .and(hasCustomer(filter.customerId()))
                .and(createdFrom(filter.createdFrom()));
        Sort sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        return orders.findBy(spec, q -> q.sortBy(sort).limit(limit).all()).stream()
                .map(o -> new OrderRow(o.getId(), o.getCustomer().getId(), o.getCustomer().getEmail(),
                        o.getStatus(), o.getTotalCents(), o.getCreatedAt()))
                .toList();
    }

    /**
     * Loads the entity and lets Hibernate's {@code @Version} check do the work: the UPDATE
     * carries {@code WHERE id = ? AND version = ?} and zero updated rows surface as an exception.
     * The explicit comparison first rejects a version the caller already knows is stale.
     */
    @Override
    @Transactional
    public OrderView updateStatus(long id, String newStatus, long expectedVersion) {
        OrderEntity order = orders.findWithDetailsById(id).orElseThrow(() -> new OrderNotFoundException(id));
        if (order.getVersion() != expectedVersion) {
            throw new ObjectOptimisticLockingFailureException(OrderEntity.class, id);
        }
        order.setStatus(newStatus);
        orders.flush();
        return toView(order);
    }

    @Override
    public List<PendingOrder> pendingOrders() {
        return orders.findPendingRows(JpaPendingOrders.PENDING);
    }

    private static OrderView toView(OrderEntity o) {
        List<OrderItemView> items = o.getItems().stream()
                .map(i -> new OrderItemView(i.getId(), i.getSku(), i.getQuantity(), i.getUnitPriceCents()))
                .toList();
        return new OrderView(o.getId(), o.getCustomer().getId(), o.getCustomer().getEmail(), o.getStatus(),
                o.getTotalCents(), o.getCreatedAt(), o.getVersion(), items);
    }

    private static Specification<OrderEntity> fetchCustomer() {
        return (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("customer");
            }
            return cb.conjunction();
        };
    }

    private static Specification<OrderEntity> hasStatus(String status) {
        return (root, query, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status);
    }

    private static Specification<OrderEntity> hasCustomer(Long customerId) {
        return (root, query, cb) -> customerId == null
                ? cb.conjunction()
                : cb.equal(root.get("customer").get("id"), customerId);
    }

    private static Specification<OrderEntity> createdFrom(OffsetDateTime from) {
        return (root, query, cb) -> from == null
                ? cb.conjunction()
                : cb.greaterThanOrEqualTo(root.get("createdAt"), from);
    }
}

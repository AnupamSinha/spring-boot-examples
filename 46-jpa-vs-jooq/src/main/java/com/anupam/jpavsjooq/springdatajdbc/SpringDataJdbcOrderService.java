package com.anupam.jpavsjooq.springdatajdbc;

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
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.HashMap;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.data.jdbc.core.JdbcAggregateOperations;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link OrderService} on Spring Data JDBC. Orders and customers are separate aggregates, so
 * there are no joins between them in derived queries: reports are hand-written
 * {@code @Query} methods, and listings that need the email load customers with a second query.
 *
 * @author Anupam
 */
@Service
@Transactional(readOnly = true)
public class SpringDataJdbcOrderService implements OrderService {

    private final OrderHeaderRepository headers;
    private final OrderWithItemsRepository withItems;
    private final CustomerRowRepository customers;
    private final JdbcAggregateOperations aggregates;

    /**
     * Creates the service.
     *
     * @param headers    the order row repository
     * @param withItems  the order-with-items repository (read side)
     * @param customers  the customer repository
     * @param aggregates the template behind the repositories, used for criteria queries
     */
    public SpringDataJdbcOrderService(OrderHeaderRepository headers, OrderWithItemsRepository withItems,
                                      CustomerRowRepository customers, JdbcAggregateOperations aggregates) {
        this.headers = headers;
        this.withItems = withItems;
        this.customers = customers;
        this.aggregates = aggregates;
    }

    @Override
    public String implementationName() {
        return "spring-data-jdbc";
    }

    @Override
    public Optional<OrderView> findById(long id) {
        return withItems.findById(id).map(o -> {
            String email = customers.findById(o.customerId()).map(CustomerRow::email).orElseThrow();
            List<OrderItemView> items = o.items().stream()
                    .sorted(Comparator.comparing(OrderItemRow::id))
                    .map(i -> new OrderItemView(i.id(), i.sku(), i.quantity(), i.unitPriceCents()))
                    .toList();
            return new OrderView(o.id(), o.customerId(), email, o.status(), o.totalCents(),
                    o.createdAt(), o.version(), items);
        });
    }

    @Override
    public List<CustomerSpend> topCustomers(OffsetDateTime since, int limit) {
        return headers.topCustomers(since, CANCELLED, limit);
    }

    @Override
    public List<MonthlyRevenue> monthlyRevenue(OffsetDateTime from, OffsetDateTime to) {
        return headers.monthlyRevenue(from, to, CANCELLED);
    }

    /**
     * Delegates to {@code saveAll}, which inserts the rows through the aggregate machinery.
     */
    @Override
    @Transactional
    public int insertOrders(List<NewOrder> newOrders) {
        List<OrderHeader> toSave = newOrders.stream()
                .map(n -> new OrderHeader(null, n.customerId(), n.status(), n.totalCents(), n.createdAt(), null))
                .toList();
        return headers.saveAll(toSave).size();
    }

    @Override
    public OrderPage nextPage(Cursor after, int pageSize) {
        List<OrderRow> rows = after == null
                ? headers.firstPage(pageSize)
                : headers.pageAfter(after.createdAt(), after.id(), pageSize);
        Cursor next = rows.size() == pageSize
                ? new Cursor(rows.getLast().createdAt(), rows.getLast().id())
                : null;
        return new OrderPage(rows, next);
    }

    /**
     * Dynamic filtering with the {@link Criteria} API. The email needs a second query because
     * orders and customers are separate aggregates.
     */
    @Override
    public List<OrderRow> search(OrderFilter filter, int limit) {
        Criteria criteria = Criteria.empty();
        if (filter.status() != null) {
            criteria = criteria.and("status").is(filter.status());
        }
        if (filter.customerId() != null) {
            criteria = criteria.and("customerId").is(filter.customerId());
        }
        if (filter.createdFrom() != null) {
            criteria = criteria.and("createdAt").greaterThanOrEquals(filter.createdFrom());
        }
        Query query = Query.query(criteria)
                .sort(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))
                .limit(limit);
        List<OrderHeader> found = aggregates.findAll(query, OrderHeader.class);
        Map<Long, String> emails = customers.findAllById(found.stream().map(OrderHeader::customerId).distinct().toList())
                .stream().collect(Collectors.toMap(CustomerRow::id, CustomerRow::email, (a, b) -> a, HashMap::new));
        return found.stream()
                .map(h -> new OrderRow(h.id(), h.customerId(), emails.get(h.customerId()), h.status(),
                        h.totalCents(), h.createdAt()))
                .toList();
    }

    /**
     * Optimistic locking through {@code @Version}: the saved copy carries the version the caller
     * expects, so the UPDATE's {@code WHERE version = ?} fails when the row has moved on, and
     * Spring Data JDBC throws {@link org.springframework.dao.OptimisticLockingFailureException}.
     */
    @Override
    @Transactional
    public OrderView updateStatus(long id, String newStatus, long expectedVersion) {
        OrderHeader current = headers.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
        headers.save(new OrderHeader(current.id(), current.customerId(), newStatus, current.totalCents(),
                current.createdAt(), expectedVersion));
        return findById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Override
    public List<PendingOrder> pendingOrders() {
        return headers.pendingOrders();
    }
}

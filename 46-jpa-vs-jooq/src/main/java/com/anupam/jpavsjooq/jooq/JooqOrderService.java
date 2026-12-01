package com.anupam.jpavsjooq.jooq;

import static com.anupam.jpavsjooq.jooq.generated.Tables.CUSTOMERS;
import static com.anupam.jpavsjooq.jooq.generated.Tables.ORDERS;
import static com.anupam.jpavsjooq.jooq.generated.Tables.ORDER_ITEMS;
import static org.jooq.impl.DSL.count;
import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.lag;
import static org.jooq.impl.DSL.orderBy;
import static org.jooq.impl.DSL.sum;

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
import com.anupam.jpavsjooq.jooq.generated.tables.records.OrdersRecord;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectField;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link OrderService} on jOOQ with classes generated from {@code schema.sql}. Every query is
 * written out; there is no lazy loading and no dirty checking, so there is no hidden SQL.
 *
 * @author Anupam
 */
@Service
@Transactional(readOnly = true)
public class JooqOrderService implements OrderService {

    /** {@code date_trunc('month', created_at)} as a plain SQL template, as in the blog post. */
    private static final Field<OffsetDateTime> MONTH = field(
            "date_trunc('month', {0})", SQLDataType.TIMESTAMPWITHTIMEZONE, ORDERS.CREATED_AT);

    private static final SelectField<?>[] ORDER_ROW_FIELDS = {
            ORDERS.ID, ORDERS.CUSTOMER_ID, CUSTOMERS.EMAIL, ORDERS.STATUS, ORDERS.TOTAL_CENTS, ORDERS.CREATED_AT
    };

    private final DSLContext dsl;

    /**
     * Creates the service.
     *
     * @param dsl the jOOQ context configured by Spring Boot
     */
    public JooqOrderService(DSLContext dsl) {
        this.dsl = dsl;
    }

    @Override
    public String implementationName() {
        return "jooq";
    }

    @Override
    public Optional<OrderView> findById(long id) {
        Record order = dsl.select(ORDERS.ID, ORDERS.CUSTOMER_ID, CUSTOMERS.EMAIL, ORDERS.STATUS,
                        ORDERS.TOTAL_CENTS, ORDERS.CREATED_AT, ORDERS.VERSION)
                .from(ORDERS)
                .join(CUSTOMERS).on(CUSTOMERS.ID.eq(ORDERS.CUSTOMER_ID))
                .where(ORDERS.ID.eq(id))
                .fetchOne();
        if (order == null) {
            return Optional.empty();
        }
        return Optional.of(toView(order, loadItems(id)));
    }

    @Override
    public List<CustomerSpend> topCustomers(OffsetDateTime since, int limit) {
        Field<BigDecimal> spent = sum(ORDERS.TOTAL_CENTS);
        Field<Integer> orderCount = count(ORDERS.ID);
        return dsl.select(CUSTOMERS.ID, CUSTOMERS.EMAIL, spent, orderCount)
                .from(CUSTOMERS)
                .join(ORDERS).on(ORDERS.CUSTOMER_ID.eq(CUSTOMERS.ID))
                .where(ORDERS.CREATED_AT.ge(since))
                .and(ORDERS.STATUS.ne(CANCELLED))
                .groupBy(CUSTOMERS.ID, CUSTOMERS.EMAIL)
                .orderBy(spent.desc(), CUSTOMERS.ID.asc())
                .limit(limit)
                .fetch(r -> new CustomerSpend(r.get(CUSTOMERS.ID), r.get(CUSTOMERS.EMAIL),
                        r.get(spent).longValue(), r.get(orderCount)));
    }

    @Override
    public List<MonthlyRevenue> monthlyRevenue(OffsetDateTime from, OffsetDateTime to) {
        // Step 1: aggregate per month in a derived table. H2 rejects LAG(SUM(..)) OVER (ORDER BY
        // date_trunc(..)) written on the grouped query itself, so the window runs one level up.
        Table<?> monthly = dsl.select(
                        MONTH.as("month_start"),
                        sum(ORDERS.TOTAL_CENTS).as("revenue"),
                        count().as("order_count"))
                .from(ORDERS)
                .where(ORDERS.CREATED_AT.ge(from).and(ORDERS.CREATED_AT.lt(to)))
                .and(ORDERS.STATUS.ne(CANCELLED))
                .groupBy(MONTH)
                .asTable("monthly");
        Field<OffsetDateTime> month = monthly.field("month_start", OffsetDateTime.class);
        Field<BigDecimal> revenue = monthly.field("revenue", BigDecimal.class);
        Field<Integer> orderCount = monthly.field("order_count", Integer.class);

        // Step 2: the window function over the monthly totals.
        Field<BigDecimal> previous = lag(revenue).over(orderBy(month));
        return dsl.select(month, revenue, previous, orderCount)
                .from(monthly)
                .orderBy(month)
                .fetch(r -> new MonthlyRevenue(r.get(month), r.get(revenue).longValue(),
                        r.get(previous) == null ? null : r.get(previous).longValue(), r.get(orderCount)));
    }

    /**
     * Inserts with {@code dsl.batchInsert}, which sends the rows as one JDBC batch.
     */
    @Override
    @Transactional
    public int insertOrders(List<NewOrder> newOrders) {
        List<OrdersRecord> records = new ArrayList<>(newOrders.size());
        for (NewOrder n : newOrders) {
            OrdersRecord r = dsl.newRecord(ORDERS);
            r.setCustomerId(n.customerId());
            r.setStatus(n.status());
            r.setTotalCents(n.totalCents());
            r.setCreatedAt(n.createdAt());
            records.add(r);
        }
        return Arrays.stream(dsl.batchInsert(records).execute()).sum();
    }

    /**
     * Keyset pagination with jOOQ's {@code seek} clause.
     */
    @Override
    public OrderPage nextPage(Cursor after, int pageSize) {
        var query = dsl.select(ORDER_ROW_FIELDS)
                .from(ORDERS)
                .join(CUSTOMERS).on(CUSTOMERS.ID.eq(ORDERS.CUSTOMER_ID))
                .orderBy(ORDERS.CREATED_AT.desc(), ORDERS.ID.desc());
        List<OrderRow> rows = (after == null
                ? query.limit(pageSize).fetch()
                : query.seek(after.createdAt(), after.id()).limit(pageSize).fetch())
                .map(JooqOrderService::toRow);
        Cursor next = rows.size() == pageSize
                ? new Cursor(rows.getLast().createdAt(), rows.getLast().id())
                : null;
        return new OrderPage(rows, next);
    }

    /**
     * Dynamic filtering: conditions are values collected in a list; an empty list means no WHERE clause.
     */
    @Override
    public List<OrderRow> search(OrderFilter filter, int limit) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.status() != null) {
            conditions.add(ORDERS.STATUS.eq(filter.status()));
        }
        if (filter.customerId() != null) {
            conditions.add(ORDERS.CUSTOMER_ID.eq(filter.customerId()));
        }
        if (filter.createdFrom() != null) {
            conditions.add(ORDERS.CREATED_AT.ge(filter.createdFrom()));
        }
        return dsl.select(ORDER_ROW_FIELDS)
                .from(ORDERS)
                .join(CUSTOMERS).on(CUSTOMERS.ID.eq(ORDERS.CUSTOMER_ID))
                .where(conditions)
                .orderBy(ORDERS.CREATED_AT.desc(), ORDERS.ID.desc())
                .limit(limit)
                .fetch(JooqOrderService::toRow);
    }

    /**
     * Optimistic locking written by hand: the UPDATE only matches the expected version and bumps it.
     * Only the named columns are written.
     */
    @Override
    @Transactional
    public OrderView updateStatus(long id, String newStatus, long expectedVersion) {
        int updated = dsl.update(ORDERS)
                .set(ORDERS.STATUS, newStatus)
                .set(ORDERS.VERSION, ORDERS.VERSION.plus(1))
                .where(ORDERS.ID.eq(id))
                .and(ORDERS.VERSION.eq(expectedVersion))
                .execute();
        if (updated == 0) {
            if (!dsl.fetchExists(ORDERS, ORDERS.ID.eq(id))) {
                throw new OrderNotFoundException(id);
            }
            throw new OptimisticLockingFailureException("Order " + id + " was modified by another transaction");
        }
        return findById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Override
    public List<PendingOrder> pendingOrders() {
        Field<Integer> items = count(ORDER_ITEMS.ID);
        return dsl.select(ORDERS.ID, CUSTOMERS.EMAIL, items)
                .from(ORDERS)
                .join(CUSTOMERS).on(CUSTOMERS.ID.eq(ORDERS.CUSTOMER_ID))
                .leftJoin(ORDER_ITEMS).on(ORDER_ITEMS.ORDER_ID.eq(ORDERS.ID))
                .where(ORDERS.STATUS.eq("PENDING"))
                .groupBy(ORDERS.ID, CUSTOMERS.EMAIL)
                .orderBy(ORDERS.ID)
                .fetch(r -> new PendingOrder(r.get(ORDERS.ID), r.get(CUSTOMERS.EMAIL), r.get(items)));
    }

    private List<OrderItemView> loadItems(long orderId) {
        return dsl.selectFrom(ORDER_ITEMS)
                .where(ORDER_ITEMS.ORDER_ID.eq(orderId))
                .orderBy(ORDER_ITEMS.ID)
                .fetch(i -> new OrderItemView(i.getId(), i.getSku(), i.getQuantity(), i.getUnitPriceCents()));
    }

    private static OrderView toView(Record r, List<OrderItemView> items) {
        return new OrderView(r.get(ORDERS.ID), r.get(ORDERS.CUSTOMER_ID), r.get(CUSTOMERS.EMAIL),
                r.get(ORDERS.STATUS), r.get(ORDERS.TOTAL_CENTS), r.get(ORDERS.CREATED_AT),
                r.get(ORDERS.VERSION), items);
    }

    private static OrderRow toRow(Record r) {
        return new OrderRow(r.get(ORDERS.ID), r.get(ORDERS.CUSTOMER_ID), r.get(CUSTOMERS.EMAIL),
                r.get(ORDERS.STATUS), r.get(ORDERS.TOTAL_CENTS), r.get(ORDERS.CREATED_AT));
    }
}

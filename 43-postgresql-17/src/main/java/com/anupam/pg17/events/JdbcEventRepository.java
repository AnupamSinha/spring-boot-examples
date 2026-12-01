package com.anupam.pg17.events;

import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@link EventRepository} backed by {@link JdbcClient}. The statements are the same as in
 * {@code sql/20-json-table.sql} and {@code sql/22-json-table-defaults.sql}.
 *
 * @author Anupam
 */
@Repository
public class JdbcEventRepository implements EventRepository {

    static final String ITEMS_SQL = """
            SELECT e.id AS event_id,
                   jt.line_no,
                   jt.sku,
                   jt.qty,
                   jt.price,
                   jt.qty * jt.price AS line_total
            FROM app_events e,
                 JSON_TABLE(
                     e.payload,
                     '$.items[*]' COLUMNS (
                         line_no FOR ORDINALITY,
                         sku     text    PATH '$.sku',
                         qty     int     PATH '$.qty',
                         price   numeric PATH '$.price'
                     )
                 ) AS jt
            WHERE e.payload ->> 'event' = 'order_placed'
            ORDER BY e.id, jt.line_no
            """;

    static final String SUMMARY_SQL = """
            SELECT e.id AS event_id,
                   jt.event,
                   jt.cust_id,
                   jt.tier,
                   jt.country,
                   jt.pay_method,
                   jt.pay_status,
                   jt.coupon
            FROM app_events e,
                 JSON_TABLE(
                     e.payload,
                     '$' COLUMNS (
                         event      text   PATH '$.event',
                         cust_id    bigint PATH '$.customer.id',
                         tier       text   PATH '$.customer.tier',
                         country    text   PATH '$.customer.country',
                         pay_method text   PATH '$.payment.method',
                         pay_status text   PATH '$.payment.status',
                         coupon     text   PATH '$.coupon' DEFAULT 'NONE' ON EMPTY
                     )
                 ) AS jt
            ORDER BY e.id
            """;

    private static final RowMapper<OrderItemRow> ITEM = (rs, i) -> new OrderItemRow(
            rs.getLong("event_id"),
            rs.getInt("line_no"),
            rs.getString("sku"),
            rs.getInt("qty"),
            rs.getBigDecimal("price"),
            rs.getBigDecimal("line_total"));

    private static final RowMapper<EventSummary> SUMMARY = (rs, i) -> new EventSummary(
            rs.getLong("event_id"),
            rs.getString("event"),
            rs.getObject("cust_id", Long.class),
            rs.getString("tier"),
            rs.getString("country"),
            rs.getString("pay_method"),
            rs.getString("pay_status"),
            rs.getString("coupon"));

    private final JdbcClient jdbc;

    /**
     * Creates the repository.
     *
     * @param jdbc JDBC client
     */
    public JdbcEventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long insert(String json) {
        return jdbc.sql("INSERT INTO app_events (payload) VALUES (CAST(:payload AS jsonb)) RETURNING id")
                .param("payload", json)
                .query(Long.class)
                .single();
    }

    @Override
    public List<OrderItemRow> findOrderItems() {
        return jdbc.sql(ITEMS_SQL).query(ITEM).list();
    }

    @Override
    public List<EventSummary> findSummaries() {
        return jdbc.sql(SUMMARY_SQL).query(SUMMARY).list();
    }
}

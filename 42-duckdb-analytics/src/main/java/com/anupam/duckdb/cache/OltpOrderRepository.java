package com.anupam.duckdb.cache;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The transactional (OLTP) order store. It is an in-memory H2 database here; in production it
 * would be PostgreSQL or MySQL. Analytical queries are deliberately <em>not</em> served from
 * here: see {@link AnalyticsCacheService}.
 */
@Repository
public class OltpOrderRepository {

    private final JdbcClient oltp;

    /**
     * Creates the repository and the schema.
     *
     * @param oltpJdbcClient JDBC client over the OLTP database
     */
    public OltpOrderRepository(JdbcClient oltpJdbcClient) {
        this.oltp = oltpJdbcClient;
        oltp.sql("""
                CREATE TABLE IF NOT EXISTS oltp_orders (
                    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
                    customer_id  BIGINT      NOT NULL,
                    country      VARCHAR(2)  NOT NULL,
                    category     VARCHAR(32) NOT NULL,
                    amount_cents BIGINT      NOT NULL,
                    created_at   TIMESTAMP   NOT NULL
                )
                """).update();
    }

    /**
     * Inserts one order.
     *
     * @param order the order to store
     * @return the generated id
     */
    public long insert(NewOrder order) {
        var keys = new org.springframework.jdbc.support.GeneratedKeyHolder();
        oltp.sql("INSERT INTO oltp_orders (customer_id, country, category, amount_cents, created_at) "
                        + "VALUES (?, ?, ?, ?, ?)")
                .params(order.customerId(), order.country(), order.category(), order.amountCents(),
                        Timestamp.valueOf(order.createdAt()))
                .update(keys, "id");
        return keys.getKey().longValue();
    }

    /**
     * Number of stored orders.
     *
     * @return the row count
     */
    public long count() {
        return oltp.sql("SELECT count(*) FROM oltp_orders").query(Long.class).single();
    }

    /**
     * The same aggregate the cache serves, computed on the OLTP database. Used to compare fresh
     * OLTP data with the cached copy.
     *
     * @return revenue per country, ordered by country
     */
    public List<CountryRevenue> revenueByCountry() {
        return oltp.sql("SELECT country, count(*) AS orders, SUM(amount_cents) AS revenue_cents "
                        + "FROM oltp_orders GROUP BY country ORDER BY country")
                .query((rs, i) -> new CountryRevenue(rs.getString("country"), rs.getLong("orders"),
                        rs.getLong("revenue_cents")))
                .list();
    }

    /**
     * Order data for insertion.
     *
     * @param customerId  customer id
     * @param country     two-letter country code
     * @param category    product category
     * @param amountCents amount in cents
     * @param createdAt   creation time
     */
    public record NewOrder(long customerId, String country, String category, long amountCents,
                           LocalDateTime createdAt) {
    }

    /**
     * Revenue of one country.
     *
     * @param country      country code
     * @param orders       number of orders
     * @param revenueCents total revenue in cents
     */
    public record CountryRevenue(String country, long orders, long revenueCents) {
    }
}

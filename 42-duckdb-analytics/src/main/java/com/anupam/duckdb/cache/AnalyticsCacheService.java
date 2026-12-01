package com.anupam.duckdb.cache;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import javax.sql.DataSource;

import com.anupam.duckdb.cache.OltpOrderRepository.CountryRevenue;
import com.anupam.duckdb.connection.DuckDbDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Analytics cache next to the OLTP database.
 *
 * <p>Orders live in the OLTP database. {@link #refresh()} copies them into the DuckDB table
 * {@code orders_cache}; dashboards read the DuckDB copy and never touch the OLTP database. The
 * copy is as fresh as the last refresh.
 *
 * <p>Concurrency: DuckDB allows one writer at a time for the same data, so refreshes are
 * serialised by a lock (one writer in this process). The swap (drop, create, bulk insert) runs in
 * a single DuckDB transaction; readers on other connections keep seeing the previous table
 * until the commit.
 */
@Service
public class AnalyticsCacheService {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsCacheService.class);
    private static final int BATCH_SIZE = 1000;

    private final DataSource oltpDataSource;
    private final DuckDbDataSource duckDataSource;
    private final JdbcClient duck;
    private final ReentrantLock writer = new ReentrantLock();
    private volatile Instant refreshedAt;

    /**
     * Creates the service.
     *
     * @param oltpDataSource   the OLTP data source (read side of the refresh)
     * @param duckDataSource   the DuckDB data source (write side of the refresh)
     * @param duckDbJdbcClient JDBC client over DuckDB (read side for dashboards)
     */
    public AnalyticsCacheService(DataSource oltpDataSource, DuckDbDataSource duckDataSource,
                                 JdbcClient duckDbJdbcClient) {
        this.oltpDataSource = oltpDataSource;
        this.duckDataSource = duckDataSource;
        this.duck = duckDbJdbcClient;
    }

    /**
     * Replaces the cache with the current OLTP orders.
     *
     * @return number of rows copied
     */
    public long refresh() {
        writer.lock();
        try (Connection oltp = oltpDataSource.getConnection();
             Connection conn = duckDataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                long rows = copy(oltp, conn);
                conn.commit();
                refreshedAt = Instant.now();
                log.info("Analytics cache refreshed: {} rows", rows);
                return rows;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Cache refresh failed", e);
        } finally {
            writer.unlock();
        }
    }

    private long copy(Connection oltp, Connection conn) throws SQLException {
        try (Statement ddl = conn.createStatement()) {
            ddl.execute("DROP TABLE IF EXISTS orders_cache");
            ddl.execute("CREATE TABLE orders_cache (order_id BIGINT, customer_id BIGINT, country VARCHAR, "
                    + "category VARCHAR, amount_cents BIGINT, created_at TIMESTAMP)");
        }
        long total = 0;
        try (Statement read = oltp.createStatement();
             PreparedStatement insert = conn.prepareStatement("INSERT INTO orders_cache VALUES (?, ?, ?, ?, ?, ?)")) {
            read.setFetchSize(BATCH_SIZE);
            try (ResultSet rs = read.executeQuery(
                    "SELECT id, customer_id, country, category, amount_cents, created_at FROM oltp_orders ORDER BY id")) {
                int pending = 0;
                while (rs.next()) {
                    insert.setLong(1, rs.getLong(1));
                    insert.setLong(2, rs.getLong(2));
                    insert.setString(3, rs.getString(3));
                    insert.setString(4, rs.getString(4));
                    insert.setLong(5, rs.getLong(5));
                    insert.setTimestamp(6, rs.getTimestamp(6));
                    insert.addBatch();
                    total++;
                    if (++pending == BATCH_SIZE) {
                        insert.executeBatch();
                        pending = 0;
                    }
                }
                if (pending > 0) {
                    insert.executeBatch();
                }
            }
        }
        return total;
    }

    /**
     * Revenue per country served from the DuckDB cache.
     *
     * @return rows ordered by country
     * @throws IllegalStateException if the cache has not been loaded yet
     */
    public List<CountryRevenue> revenueByCountry() {
        if (refreshedAt == null) {
            throw new CacheNotLoadedException("The analytics cache has not been loaded yet");
        }
        return duck.sql("SELECT country, count(*) AS orders, CAST(sum(amount_cents) AS BIGINT) AS revenue_cents "
                        + "FROM orders_cache GROUP BY country ORDER BY country")
                .query((rs, i) -> new CountryRevenue(rs.getString("country"), rs.getLong("orders"),
                        rs.getLong("revenue_cents")))
                .list();
    }

    /**
     * Current state of the cache.
     *
     * @return row count and last refresh time ({@code null} values if never loaded)
     */
    public CacheStatus status() {
        Instant at = refreshedAt;
        if (at == null) {
            return new CacheStatus(0, null);
        }
        long rows = duck.sql("SELECT count(*) FROM orders_cache").query(Long.class).single();
        return new CacheStatus(rows, at);
    }

    /**
     * State of the cache.
     *
     * @param rows        rows in the cache
     * @param refreshedAt time of the last successful refresh, {@code null} if never loaded
     */
    public record CacheStatus(long rows, Instant refreshedAt) {
    }

    /** Thrown when the cache is queried before the first refresh. Mapped to HTTP 503. */
    public static class CacheNotLoadedException extends RuntimeException {
        /**
         * Creates the exception.
         *
         * @param message explanation
         */
        public CacheNotLoadedException(String message) {
            super(message);
        }
    }
}

package com.anupam.duckdb.query;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.function.Consumer;

import com.anupam.duckdb.connection.DuckDbDataSource;
import com.anupam.duckdb.data.SampleDataService;
import org.springframework.stereotype.Service;

/**
 * Streams a large result row by row instead of building a list.
 *
 * <p>Plain JDBC is used on purpose: the connection and the result set must stay open while the
 * caller consumes rows. The data source enables the driver option {@code jdbc_stream_results}, so
 * DuckDB hands rows over lazily and memory use stays bounded by the fetch size, not by the
 * result size. The connection is borrowed for the whole stream, so keep consumers fast and
 * never share the connection between threads.
 */
@Service
public class OrderStreamService {

    /** Rows requested from the driver per round trip into the engine. */
    static final int FETCH_SIZE = 2048;

    private final DuckDbDataSource dataSource;
    private final SampleDataService data;

    /**
     * Creates the service.
     *
     * @param dataSource DuckDB data source
     * @param data       locator for the sample files
     */
    public OrderStreamService(DuckDbDataSource dataSource, SampleDataService data) {
        this.dataSource = dataSource;
        this.data = data;
    }

    /**
     * Reads orders in {@code order_id} order and passes each to {@code sink}.
     *
     * @param source  file format to read
     * @param country optional country filter (bound parameter); {@code null} for all countries
     * @param limit   maximum number of rows; {@code 0} or negative means no limit
     * @param sink    receives each row; throw an exception to abort the stream
     * @return number of rows delivered
     */
    public long stream(Source source, String country, long limit, Consumer<OrderRow> sink) {
        requireCountry(country);
        String sql = "SELECT order_id, customer_id, country, category, amount_cents, created_at FROM "
                + source.relation()
                + (country == null ? "" : " WHERE country = ?")
                + " ORDER BY order_id"
                + (limit > 0 ? " LIMIT ?" : "");
        long count = 0;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setFetchSize(FETCH_SIZE);
            int idx = 1;
            ps.setString(idx++, data.path(source).toString());
            if (country != null) {
                ps.setString(idx++, country.toUpperCase());
            }
            if (limit > 0) {
                ps.setLong(idx, limit);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    sink.accept(new OrderRow(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                            rs.getLong(5), rs.getObject(6, LocalDateTime.class)));
                    count++;
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Streaming query failed", e);
        }
        return count;
    }

    /**
     * Validates an optional country filter.
     *
     * @param country value from a request, may be {@code null}
     * @throws InvalidRequestException if present and not a 2-letter code
     */
    public static void requireCountry(String country) {
        if (country != null && !country.matches("[A-Za-z]{2}")) {
            throw new InvalidRequestException("country must be a 2-letter code");
        }
    }

    /**
     * One order as stored in the sample files.
     *
     * @param orderId     order id
     * @param customerId  customer id
     * @param country     country code
     * @param category    product category
     * @param amountCents amount in cents
     * @param createdAt   creation timestamp
     */
    public record OrderRow(long orderId, long customerId, String country, String category, long amountCents,
                           LocalDateTime createdAt) {
    }
}

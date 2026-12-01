package com.anupam.duckdb.query;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.anupam.duckdb.connection.DuckDbDataSource;
import com.anupam.duckdb.data.SampleDataService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Analytical queries run by DuckDB directly over the sample Parquet or CSV files.
 *
 * <p>SQL safety rules used throughout:
 * <ul>
 *   <li>Every value (file path, limits, dates, filter values) is a bound {@code ?} parameter.</li>
 *   <li>Identifiers that cannot be bound (column names, sort keys, sort direction) come only from
 *       the {@link Dimension}, {@link SortField} and {@link Source} enums, which are the
 *       whitelist. A request value that is not a constant is rejected before any SQL is built.</li>
 * </ul>
 */
@Service
public class AnalyticsQueryService {

    /** Largest {@code limit} / {@code n} accepted by any query. */
    public static final int MAX_LIMIT = 1000;

    private final JdbcClient duck;
    private final SampleDataService data;

    /**
     * Creates the service.
     *
     * @param duckDbJdbcClient JDBC client over DuckDB
     * @param data             locator for the sample files
     */
    public AnalyticsQueryService(JdbcClient duckDbJdbcClient, SampleDataService data) {
        this.duck = duckDbJdbcClient;
        this.data = data;
    }

    /**
     * Revenue per group: order count, total and average order value (GROUP BY).
     *
     * @param source    file format to read
     * @param groupBy   grouping column
     * @param sort      sort column
     * @param direction {@code ASC} or {@code DESC} as returned by {@link SortField#direction(String)}
     * @param limit     maximum number of groups, 1..{@value #MAX_LIMIT}
     * @return rows ordered by {@code sort}, ties broken by group key
     */
    public List<GroupRevenue> revenueBy(Source source, Dimension groupBy, SortField sort, String direction, int limit) {
        requireLimit(limit, "limit");
        // groupBy.column(), sort.column() and direction come from enums / a fixed two-value check.
        String sql = "SELECT CAST(" + groupBy.column() + " AS VARCHAR) AS group_key, "
                + "count(*) AS orders, "
                + "CAST(sum(amount_cents) AS BIGINT) AS revenue_cents, "
                + "avg(amount_cents) AS avg_order_cents "
                + "FROM " + source.relation() + " "
                + "GROUP BY 1 ORDER BY " + sort.column() + " " + safeDirection(direction) + ", group_key ASC "
                + "LIMIT ?";
        return duck.sql(sql)
                .param(path(source))
                .param(limit)
                .query((rs, i) -> new GroupRevenue(rs.getString("group_key"), rs.getLong("orders"),
                        rs.getLong("revenue_cents"), rs.getDouble("avg_order_cents")))
                .list();
    }

    /**
     * Daily revenue with a rolling 7-day average (window function). The window is evaluated over
     * the days inside {@code [from, to]}; days without orders do not appear and do not count
     * toward the 7 rows.
     *
     * @param source file format to read
     * @param from   first day, inclusive
     * @param to     last day, inclusive
     * @return one row per day with orders, ordered by day
     */
    public List<DailyRevenue> dailyRevenue(Source source, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new InvalidRequestException("from and to are required and from must not be after to");
        }
        String sql = "SELECT CAST(created_at AS DATE) AS day, "
                + "CAST(sum(amount_cents) AS BIGINT) AS revenue_cents, "
                + "avg(sum(amount_cents)) OVER (ORDER BY CAST(created_at AS DATE) "
                + "ROWS BETWEEN 6 PRECEDING AND CURRENT ROW) AS rolling_7d_avg "
                + "FROM " + source.relation() + " "
                + "WHERE CAST(created_at AS DATE) BETWEEN ? AND ? "
                + "GROUP BY 1 ORDER BY 1";
        return duck.sql(sql)
                .param(path(source))
                .param(from)
                .param(to)
                .query((rs, i) -> new DailyRevenue(rs.getObject("day", LocalDate.class),
                        rs.getLong("revenue_cents"), rs.getDouble("rolling_7d_avg")))
                .list();
    }

    /**
     * The {@code n} largest orders in each group, using {@code row_number()} over a partition.
     * Ties on amount are broken by the lower order id, so the result is deterministic.
     *
     * @param source  file format to read
     * @param groupBy partition column
     * @param n       orders per group, 1..{@value #MAX_LIMIT}
     * @return rows ordered by group key then rank
     */
    public List<TopOrder> topOrdersPerGroup(Source source, Dimension groupBy, int n) {
        requireLimit(n, "n");
        String sql = "SELECT group_key, rn, order_id, customer_id, amount_cents FROM ("
                + "SELECT CAST(" + groupBy.column() + " AS VARCHAR) AS group_key, order_id, customer_id, amount_cents, "
                + "row_number() OVER (PARTITION BY " + groupBy.column()
                + " ORDER BY amount_cents DESC, order_id ASC) AS rn "
                + "FROM " + source.relation() + ") ranked "
                + "WHERE rn <= ? ORDER BY group_key, rn";
        return duck.sql(sql)
                .param(path(source))
                .param(n)
                .query((rs, i) -> new TopOrder(rs.getString("group_key"), rs.getInt("rn"),
                        rs.getLong("order_id"), rs.getLong("customer_id"), rs.getLong("amount_cents")))
                .list();
    }

    /**
     * Order amount percentiles per group (continuous quantiles: linear interpolation between the
     * two closest values).
     *
     * @param source  file format to read
     * @param groupBy grouping column
     * @return rows ordered by group key
     */
    public List<GroupPercentiles> percentiles(Source source, Dimension groupBy) {
        String sql = "SELECT CAST(" + groupBy.column() + " AS VARCHAR) AS group_key, count(*) AS orders, "
                + "quantile_cont(amount_cents, 0.5) AS p50, "
                + "quantile_cont(amount_cents, 0.9) AS p90, "
                + "quantile_cont(amount_cents, 0.99) AS p99 "
                + "FROM " + source.relation() + " GROUP BY 1 ORDER BY 1";
        return duck.sql(sql)
                .param(path(source))
                .query((rs, i) -> new GroupPercentiles(rs.getString("group_key"), rs.getLong("orders"),
                        rs.getDouble("p50"), rs.getDouble("p90"), rs.getDouble("p99")))
                .list();
    }

    /**
     * Revenue matrix: one row per value of {@code rows}, one column per value of {@code columns}.
     *
     * <p>DuckDB's {@code PIVOT} statement cannot take bound parameters when its columns are
     * discovered from the data. This method reads the distinct column values first and builds the
     * pivot with one {@code sum(...) FILTER (WHERE col = ?)} aggregate per value, each value bound
     * as a parameter.
     *
     * @param source  file format to read
     * @param rows    dimension on the vertical axis
     * @param columns dimension on the horizontal axis; must differ from {@code rows}
     * @return the pivot table; missing combinations are 0
     */
    public PivotTable pivotRevenue(Source source, Dimension rows, Dimension columns) {
        if (rows == columns) {
            throw new InvalidRequestException("rows and columns must be different dimensions");
        }
        List<String> columnValues = duck.sql("SELECT DISTINCT CAST(" + columns.column() + " AS VARCHAR) AS v FROM "
                        + source.relation() + " ORDER BY v LIMIT " + MAX_LIMIT)
                .param(path(source))
                .query(String.class)
                .list();

        StringBuilder sql = new StringBuilder("SELECT CAST(" + rows.column() + " AS VARCHAR) AS row_key");
        for (int i = 0; i < columnValues.size(); i++) {
            sql.append(", CAST(coalesce(sum(amount_cents) FILTER (WHERE CAST(")
                    .append(columns.column()).append(" AS VARCHAR) = ?), 0) AS BIGINT) AS c").append(i);
        }
        sql.append(" FROM ").append(source.relation()).append(" GROUP BY 1 ORDER BY 1");

        // Placeholder order in the text: the filter values (SELECT list) first, then the path.
        List<Object> params = new ArrayList<>(columnValues);
        params.add(path(source));
        List<PivotRow> pivotRows = duck.sql(sql.toString())
                .params(params)
                .query((rs, idx) -> {
                    Map<String, Long> values = new LinkedHashMap<>();
                    for (int i = 0; i < columnValues.size(); i++) {
                        values.put(columnValues.get(i), rs.getLong("c" + i));
                    }
                    return new PivotRow(rs.getString("row_key"), values);
                })
                .list();
        return new PivotTable(rows.name().toLowerCase(), columns.name().toLowerCase(), columnValues, pivotRows);
    }

    private String path(Source source) {
        return data.path(source).toString();
    }

    private static String safeDirection(String direction) {
        // Defence in depth: only the two keywords can reach the SQL text.
        if ("ASC".equals(direction) || "DESC".equals(direction)) {
            return direction;
        }
        throw new InvalidRequestException("Invalid direction. Allowed: asc, desc");
    }

    private static void requireLimit(int value, String name) {
        if (value < 1 || value > MAX_LIMIT) {
            throw new InvalidRequestException(name + " must be between 1 and " + MAX_LIMIT);
        }
    }

    /**
     * One group of {@link #revenueBy}.
     *
     * @param key           group value
     * @param orders        number of orders
     * @param revenueCents  total revenue in cents
     * @param avgOrderCents average order value in cents
     */
    public record GroupRevenue(String key, long orders, long revenueCents, double avgOrderCents) {
    }

    /**
     * One day of {@link #dailyRevenue}.
     *
     * @param day           calendar day
     * @param revenueCents  revenue of that day in cents
     * @param rolling7dAvg  average of the daily revenue over this and the six previous rows
     */
    public record DailyRevenue(LocalDate day, long revenueCents, double rolling7dAvg) {
    }

    /**
     * One row of {@link #topOrdersPerGroup}.
     *
     * @param group       group value
     * @param rank        1-based rank inside the group
     * @param orderId     order id
     * @param customerId  customer id
     * @param amountCents order amount in cents
     */
    public record TopOrder(String group, int rank, long orderId, long customerId, long amountCents) {
    }

    /**
     * One group of {@link #percentiles}.
     *
     * @param key    group value
     * @param orders number of orders
     * @param p50    median amount in cents
     * @param p90    90th percentile in cents
     * @param p99    99th percentile in cents
     */
    public record GroupPercentiles(String key, long orders, double p50, double p90, double p99) {
    }

    /**
     * Result of {@link #pivotRevenue}.
     *
     * @param rowDimension    name of the row dimension
     * @param columnDimension name of the column dimension
     * @param columns         column values in order
     * @param rows            one entry per row value
     */
    public record PivotTable(String rowDimension, String columnDimension, List<String> columns, List<PivotRow> rows) {
    }

    /**
     * One row of a {@link PivotTable}.
     *
     * @param key    row value
     * @param values revenue in cents per column value
     */
    public record PivotRow(String key, Map<String, Long> values) {
    }
}

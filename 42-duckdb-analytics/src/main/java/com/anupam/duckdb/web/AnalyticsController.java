package com.anupam.duckdb.web;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.List;

import com.anupam.duckdb.data.SampleDataService;
import com.anupam.duckdb.query.AnalyticsQueryService;
import com.anupam.duckdb.query.AnalyticsQueryService.DailyRevenue;
import com.anupam.duckdb.query.AnalyticsQueryService.GroupPercentiles;
import com.anupam.duckdb.query.AnalyticsQueryService.GroupRevenue;
import com.anupam.duckdb.query.AnalyticsQueryService.PivotTable;
import com.anupam.duckdb.query.AnalyticsQueryService.TopOrder;
import com.anupam.duckdb.query.Dimension;
import com.anupam.duckdb.query.OrderStreamService;
import com.anupam.duckdb.query.SortField;
import com.anupam.duckdb.query.Source;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Read-only analytical endpoints over the sample Parquet / CSV files. Every request parameter
 * that selects a column, sort key or file format is checked against an enum whitelist; invalid
 * values yield HTTP 400.
 */
@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsQueryService queries;
    private final OrderStreamService streams;
    private final SampleDataService data;
    private final ObjectMapper mapper;

    /**
     * Creates the controller.
     *
     * @param queries analytical queries
     * @param streams result streaming
     * @param data    sample file locator
     * @param mapper  JSON serialiser for the NDJSON stream
     */
    public AnalyticsController(AnalyticsQueryService queries, OrderStreamService streams, SampleDataService data,
                               ObjectMapper mapper) {
        this.queries = queries;
        this.streams = streams;
        this.data = data;
        this.mapper = mapper;
    }

    /**
     * Revenue per group.
     *
     * @param source    {@code parquet} (default) or {@code csv}
     * @param groupBy   {@code country} (default), {@code category} or {@code customer}
     * @param sort      {@code key}, {@code orders}, {@code revenue} (default) or {@code average}
     * @param direction {@code asc} or {@code desc} (default)
     * @param limit     maximum groups, 1..1000
     * @return the groups
     */
    @GetMapping("/revenue")
    public List<GroupRevenue> revenue(@RequestParam(required = false) String source,
                                      @RequestParam(defaultValue = "country") String groupBy,
                                      @RequestParam(required = false) String sort,
                                      @RequestParam(required = false) String direction,
                                      @RequestParam(defaultValue = "100") int limit) {
        Source src = Source.parse(source);
        Dimension dim = Dimension.parse(groupBy, "groupBy");
        SortField sortField = SortField.parse(sort);
        String dir = SortField.direction(direction);
        data.requireFiles();
        return queries.revenueBy(src, dim, sortField, dir, limit);
    }

    /**
     * Daily revenue with a rolling 7-day average.
     *
     * @param source {@code parquet} (default) or {@code csv}
     * @param from   first day (ISO date), default 2024-01-01
     * @param to     last day (ISO date), default 2024-12-31
     * @return one row per day with orders
     */
    @GetMapping("/daily")
    public List<DailyRevenue> daily(@RequestParam(required = false) String source,
                                    @RequestParam(defaultValue = "2024-01-01")
                                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(defaultValue = "2024-12-31")
                                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Source src = Source.parse(source);
        data.requireFiles();
        return queries.dailyRevenue(src, from, to);
    }

    /**
     * Largest orders per group.
     *
     * @param source  {@code parquet} (default) or {@code csv}
     * @param groupBy {@code country} (default), {@code category} or {@code customer}
     * @param n       orders per group, 1..1000
     * @return ranked orders
     */
    @GetMapping("/top-orders")
    public List<TopOrder> topOrders(@RequestParam(required = false) String source,
                                    @RequestParam(defaultValue = "country") String groupBy,
                                    @RequestParam(defaultValue = "3") int n) {
        Source src = Source.parse(source);
        Dimension dim = Dimension.parse(groupBy, "groupBy");
        data.requireFiles();
        return queries.topOrdersPerGroup(src, dim, n);
    }

    /**
     * Amount percentiles per group.
     *
     * @param source  {@code parquet} (default) or {@code csv}
     * @param groupBy {@code country} (default), {@code category} or {@code customer}
     * @return p50, p90 and p99 per group
     */
    @GetMapping("/percentiles")
    public List<GroupPercentiles> percentiles(@RequestParam(required = false) String source,
                                              @RequestParam(defaultValue = "country") String groupBy) {
        Source src = Source.parse(source);
        Dimension dim = Dimension.parse(groupBy, "groupBy");
        data.requireFiles();
        return queries.percentiles(src, dim);
    }

    /**
     * Revenue matrix.
     *
     * @param source  {@code parquet} (default) or {@code csv}
     * @param rows    row dimension, default {@code country}
     * @param columns column dimension, default {@code category}
     * @return the pivot table
     */
    @GetMapping("/pivot")
    public PivotTable pivot(@RequestParam(required = false) String source,
                            @RequestParam(defaultValue = "country") String rows,
                            @RequestParam(defaultValue = "category") String columns) {
        Source src = Source.parse(source);
        Dimension r = Dimension.parse(rows, "rows");
        Dimension c = Dimension.parse(columns, "columns");
        data.requireFiles();
        return queries.pivotRevenue(src, r, c);
    }

    /**
     * Streams orders as newline-delimited JSON, one object per line, without building the full
     * result in memory.
     *
     * @param source  {@code parquet} (default) or {@code csv}
     * @param country optional two-letter country filter
     * @param limit   maximum rows; 0 (default) means all
     * @return the NDJSON stream
     */
    @GetMapping(value = "/orders/stream", produces = "application/x-ndjson")
    public ResponseEntity<StreamingResponseBody> streamOrders(@RequestParam(required = false) String source,
                                                              @RequestParam(required = false) String country,
                                                              @RequestParam(defaultValue = "0") long limit) {
        Source src = Source.parse(source);
        OrderStreamService.requireCountry(country);
        data.requireFiles();
        StreamingResponseBody body = (OutputStream out) -> streams.stream(src, country, limit, row -> {
            try {
                out.write(mapper.writeValueAsBytes(row));
                out.write('\n');
            } catch (IOException e) {
                // Client went away: abort the query and release the connection.
                throw new java.io.UncheckedIOException(e);
            }
        });
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/x-ndjson")).body(body);
    }
}

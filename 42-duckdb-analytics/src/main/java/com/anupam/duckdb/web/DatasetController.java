package com.anupam.duckdb.web;

import java.util.List;
import java.util.Map;

import com.anupam.duckdb.cache.AnalyticsCacheService;
import com.anupam.duckdb.cache.AnalyticsCacheService.CacheStatus;
import com.anupam.duckdb.cache.OltpOrderRepository;
import com.anupam.duckdb.cache.OltpOrderRepository.CountryRevenue;
import com.anupam.duckdb.cache.OltpOrderRepository.NewOrder;
import com.anupam.duckdb.config.DuckDbProperties;
import com.anupam.duckdb.data.SampleDataService;
import com.anupam.duckdb.data.SampleDataService.GeneratedDataset;
import com.anupam.duckdb.export.ExportDataset;
import com.anupam.duckdb.export.ExportService;
import com.anupam.duckdb.export.ExportService.ExportResult;
import com.anupam.duckdb.query.Source;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints for dataset generation, Parquet exports and the OLTP-to-DuckDB analytics cache.
 */
@RestController
public class DatasetController {

    private final SampleDataService data;
    private final ExportService exports;
    private final AnalyticsCacheService cache;
    private final OltpOrderRepository oltp;
    private final DuckDbProperties props;

    /**
     * Creates the controller.
     *
     * @param data    sample data generator
     * @param exports export service
     * @param cache   analytics cache
     * @param oltp    OLTP repository
     * @param props   application settings
     */
    public DatasetController(SampleDataService data, ExportService exports, AnalyticsCacheService cache,
                             OltpOrderRepository oltp, DuckDbProperties props) {
        this.data = data;
        this.exports = exports;
        this.cache = cache;
        this.oltp = oltp;
        this.props = props;
    }

    /**
     * Regenerates the sample Parquet and CSV files.
     *
     * @param rows number of orders; defaults to {@code duckdb.sample.rows}
     * @return where the files were written
     */
    @PostMapping("/api/dataset/generate")
    public GeneratedDataset generate(@RequestParam(required = false) Integer rows) {
        return data.generate(rows == null ? props.sample().rows() : rows);
    }

    /**
     * Whether the sample files exist.
     *
     * @return a small status map
     */
    @GetMapping("/api/dataset")
    public Map<String, Object> dataset() {
        return Map.of("generated", data.filesExist(), "exportDir", exports.exportDir().toString());
    }

    /**
     * Writes a result set to a Parquet file in the fixed export directory.
     *
     * @param request what to export and under which name
     * @return the written file with HTTP 201
     */
    @PostMapping("/api/exports")
    public ResponseEntity<ExportResult> export(@Valid @RequestBody ExportRequest request) {
        data.requireFiles();
        ExportResult result = exports.export(request.name(), ExportDataset.parse(request.dataset()),
                Source.parse(request.source()), request.overwrite());
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    /**
     * Lists the exports.
     *
     * @return exports ordered by name
     */
    @GetMapping("/api/exports")
    public List<ExportResult> listExports() {
        return exports.list();
    }

    /**
     * Reads the first rows of an export back from Parquet.
     *
     * @param name  export name
     * @param limit maximum rows, 1..1000
     * @return rows as maps
     */
    @GetMapping("/api/exports/{name}")
    public List<Map<String, Object>> previewExport(@PathVariable String name,
                                                   @RequestParam(defaultValue = "20") int limit) {
        return exports.preview(name, limit);
    }

    /**
     * State of the analytics cache.
     *
     * @return row count and last refresh time
     */
    @GetMapping("/api/cache/status")
    public CacheStatus cacheStatus() {
        return cache.status();
    }

    /**
     * Reloads the cache from the OLTP database.
     *
     * @return the new state
     */
    @PostMapping("/api/cache/refresh")
    public CacheStatus refreshCache() {
        cache.refresh();
        return cache.status();
    }

    /**
     * Revenue per country from the DuckDB cache (possibly stale).
     *
     * @return rows ordered by country
     */
    @GetMapping("/api/cache/revenue-by-country")
    public List<CountryRevenue> cachedRevenue() {
        return cache.revenueByCountry();
    }

    /**
     * Revenue per country computed on the OLTP database (always current).
     *
     * @return rows ordered by country
     */
    @GetMapping("/api/oltp/revenue-by-country")
    public List<CountryRevenue> oltpRevenue() {
        return oltp.revenueByCountry();
    }

    /**
     * Inserts an order into the OLTP database. The cache does not see it until the next refresh.
     *
     * @param request the order
     * @return the new order id with HTTP 201
     */
    @PostMapping("/api/oltp/orders")
    public ResponseEntity<Map<String, Long>> addOrder(@Valid @RequestBody OrderRequest request) {
        long id = oltp.insert(new NewOrder(request.customerId(), request.country(), request.category(),
                request.amountCents(), LocalDateTime.now()));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id));
    }

    /**
     * Export request body.
     *
     * @param name      file name without extension
     * @param dataset   {@code revenue-by-country}, {@code revenue-by-category} or {@code daily-revenue}
     * @param source    {@code parquet} (default) or {@code csv}
     * @param overwrite whether an existing export may be replaced
     */
    public record ExportRequest(@NotBlank String name, @NotBlank String dataset, String source, boolean overwrite) {
    }

    /**
     * New OLTP order body.
     *
     * @param customerId  customer id, at least 1
     * @param country     two uppercase letters
     * @param category    letters, up to 32
     * @param amountCents amount in cents, 1..10,000,000
     */
    public record OrderRequest(
            @Min(1) long customerId,
            @NotNull @Pattern(regexp = "[A-Z]{2}") String country,
            @NotNull @Pattern(regexp = "[a-z]{1,32}") String category,
            @Min(1) @Max(10_000_000) long amountCents) {
    }
}

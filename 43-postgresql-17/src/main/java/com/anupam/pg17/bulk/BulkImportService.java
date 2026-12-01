package com.anupam.pg17.bulk;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Checks an uploaded CSV before it reaches COPY: expected header, at least one data line, size limit.
 * Value-level problems (for example text in a numeric column) are left to {@code ON_ERROR ignore}.
 *
 * @author Anupam
 */
@Service
public class BulkImportService {

    /** Header the CSV must start with. */
    static final List<String> EXPECTED_HEADER = List.of("order_id", "customer_id", "total", "status");
    /** Largest accepted CSV, in characters. */
    static final int MAX_CHARS = 5_000_000;

    private final CsvBulkLoader loader;

    /**
     * Creates the service.
     *
     * @param loader bulk loader
     */
    public BulkImportService(CsvBulkLoader loader) {
        this.loader = loader;
    }

    /**
     * Validates and loads a CSV.
     *
     * @param csv CSV text with header {@code order_id,customer_id,total,status}
     * @return rows loaded and notices
     * @throws IllegalArgumentException if the CSV fails the checks
     * @throws BulkLoadException        if PostgreSQL rejects the load
     */
    public ImportResult importOrders(String csv) {
        if (csv == null || csv.isBlank()) {
            throw new IllegalArgumentException("csv body must not be empty");
        }
        if (csv.length() > MAX_CHARS) {
            throw new IllegalArgumentException("csv body is larger than " + MAX_CHARS + " characters");
        }
        String[] lines = csv.strip().split("\\R", -1);
        List<String> header = Arrays.stream(lines[0].split(",", -1))
                .map(s -> s.strip().toLowerCase(Locale.ROOT))
                .toList();
        if (!header.equals(EXPECTED_HEADER)) {
            throw new IllegalArgumentException("header must be " + String.join(",", EXPECTED_HEADER));
        }
        if (lines.length < 2 || lines[1].isBlank()) {
            throw new IllegalArgumentException("csv has a header but no data lines");
        }
        String text = csv.strip();
        return loader.load(text + "\n");
    }
}

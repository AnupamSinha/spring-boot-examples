package com.anupam.duckdb;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Base class: starts the application with an in-memory DuckDB, a temporary data directory and a
 * 10,000-row dataset. All subclasses share one cached application context.
 */
@SpringBootTest(properties = {
        "duckdb.sample.rows=" + AbstractDuckDbTest.ROWS,
        "duckdb.sample.generate-on-startup=true",
        "duckdb.cache.refresh-interval=PT24H"
})
@AutoConfigureMockMvc
public abstract class AbstractDuckDbTest {

    public static final int ROWS = 10_000;

    static final Path BASE;

    static {
        try {
            BASE = Files.createTempDirectory("duckdb-analytics-test");
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void dirs(DynamicPropertyRegistry registry) {
        registry.add("duckdb.data-dir", () -> BASE.resolve("data").toString());
        registry.add("duckdb.export-dir", () -> BASE.resolve("exports").toString());
    }

    protected static final Reference REF = new Reference(ROWS);
}

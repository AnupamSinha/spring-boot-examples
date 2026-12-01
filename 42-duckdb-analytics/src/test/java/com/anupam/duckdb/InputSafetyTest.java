package com.anupam.duckdb;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.anupam.duckdb.export.ExportDataset;
import com.anupam.duckdb.export.ExportService;
import com.anupam.duckdb.query.Dimension;
import com.anupam.duckdb.query.InvalidRequestException;
import com.anupam.duckdb.query.OrderStreamService;
import com.anupam.duckdb.query.SortField;
import com.anupam.duckdb.query.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SQL injection and path traversal attempts must be rejected before they reach DuckDB. */
class InputSafetyTest extends AbstractDuckDbTest {

    private static final String[] INJECTIONS = {
            "country; DROP TABLE orders_cache",
            "country) UNION SELECT 1--",
            "1; SELECT 1",
            "' OR '1'='1",
            "revenue_cents DESC, (SELECT 1)",
            "customer_id, order_id",
    };

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ExportService exports;
    @Autowired
    private JdbcClient duckDbJdbcClient;

    @Test
    void shouldRejectInjectedGroupByAndSortValues() {
        for (String attack : INJECTIONS) {
            assertThatThrownBy(() -> Dimension.parse(attack, "groupBy")).isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> SortField.parse(attack)).isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> SortField.direction(attack)).isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> Source.parse(attack)).isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> ExportDataset.parse(attack)).isInstanceOf(InvalidRequestException.class);
        }
    }

    @Test
    void shouldRejectInjectedValuesOverHttp() throws Exception {
        for (String attack : INJECTIONS) {
            mvc.perform(get("/api/analytics/revenue").param("groupBy", attack)).andExpect(status().isBadRequest());
            mvc.perform(get("/api/analytics/revenue").param("sort", attack)).andExpect(status().isBadRequest());
            mvc.perform(get("/api/analytics/revenue").param("direction", attack)).andExpect(status().isBadRequest());
            mvc.perform(get("/api/analytics/revenue").param("source", attack)).andExpect(status().isBadRequest());
            mvc.perform(get("/api/analytics/top-orders").param("groupBy", attack)).andExpect(status().isBadRequest());
            mvc.perform(get("/api/analytics/pivot").param("rows", attack)).andExpect(status().isBadRequest());
            mvc.perform(get("/api/analytics/orders/stream").param("country", attack)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void shouldTreatSqlInTheStreamCountryFilterAsRejectedInput() {
        assertThatThrownBy(() -> OrderStreamService.requireCountry("US' OR '1'='1"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void shouldStillWorkAfterAttacks() {
        Long rows = duckDbJdbcClient.sql("SELECT count(*) FROM orders_cache").query(Long.class).single();
        assertThat(rows).isGreaterThanOrEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"../escape", "..", "a/b", "a\\b", "/etc/passwd", "C:\\x", "name.parquet", ".hidden",
            "", " ", "a b", "%2e%2e%2fescape", "x'); COPY",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void shouldRejectUnsafeExportNames(String name) {
        assertThatThrownBy(() -> exports.resolve(name)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> exports.export(name, ExportDataset.REVENUE_BY_COUNTRY, Source.PARQUET, true))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> exports.preview(name, 5)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void shouldNeverWriteOutsideTheExportDirectory() throws Exception {
        Path outside = exports.exportDir().getParent().resolve("escape.parquet");
        Files.deleteIfExists(outside);

        mvc.perform(post("/api/exports").contentType("application/json")
                        .content("{\"name\":\"../escape\",\"dataset\":\"revenue-by-country\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/exports/..%2Fescape")).andExpect(status().is4xxClientError());

        assertThat(outside).doesNotExist();
        try (var files = Files.list(exports.exportDir())) {
            List<Path> leftovers = files.filter(p -> p.getFileName().toString().startsWith(".tmp-")).toList();
            assertThat(leftovers).isEmpty();
        }
    }

    @Test
    void shouldRejectSymbolicLinkInsideTheExportDirectory() throws Exception {
        Path target = Files.createTempFile("duckdb-link-target", ".parquet");
        Path link = exports.exportDir().resolve("linked.parquet");
        Files.deleteIfExists(link);
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | java.io.IOException e) {
            return; // platform without symlink support
        }
        try {
            assertThatThrownBy(() -> exports.resolve("linked")).isInstanceOf(InvalidRequestException.class);
        } finally {
            Files.deleteIfExists(link);
            Files.deleteIfExists(target);
        }
    }
}

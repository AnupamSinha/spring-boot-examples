package com.anupam.duckdb;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import com.anupam.duckdb.export.ExportDataset;
import com.anupam.duckdb.export.ExportService;
import com.anupam.duckdb.export.ExportService.ExportExistsException;
import com.anupam.duckdb.export.ExportService.ExportNotFoundException;
import com.anupam.duckdb.export.ExportService.ExportResult;
import com.anupam.duckdb.query.Source;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Parquet export and read-back. */
class ExportServiceTest extends AbstractDuckDbTest {

    @Autowired
    private ExportService exports;
    @Autowired
    private JdbcClient duckDbJdbcClient;

    @Test
    void shouldRoundTripRevenueByCountryThroughParquet() {
        ExportResult result = exports.export("rt-country", ExportDataset.REVENUE_BY_COUNTRY, Source.PARQUET, true);

        assertThat(result.rows()).isEqualTo(5);
        assertThat(result.bytes()).isPositive();
        assertThat(Files.isRegularFile(exports.exportDir().resolve("rt-country.parquet"))).isTrue();

        List<Map<String, Object>> rows = exports.preview("rt-country", 10);
        Map<String, Long> revenue = REF.revenueBy(Reference.Order::country);
        Map<String, Long> counts = REF.countBy(Reference.Order::country);
        assertThat(rows).hasSize(5);
        for (Map<String, Object> row : rows) {
            String country = (String) row.get("country");
            assertThat(((Number) row.get("revenue_cents")).longValue()).isEqualTo(revenue.get(country));
            assertThat(((Number) row.get("orders")).longValue()).isEqualTo(counts.get(country));
        }
    }

    @Test
    void shouldPreserveSchemaAndTotalsWhenReadBackDirectly() {
        exports.export("rt-daily", ExportDataset.DAILY_REVENUE, Source.CSV, true);

        String file = exports.resolve("rt-daily").toString();
        Long days = duckDbJdbcClient.sql("SELECT count(*) FROM read_parquet(?)").param(file).query(Long.class).single();
        Long total = duckDbJdbcClient.sql("SELECT sum(revenue_cents) FROM read_parquet(?)").param(file)
                .query(Long.class).single();
        String type = duckDbJdbcClient.sql("SELECT column_type FROM (DESCRIBE SELECT * FROM read_parquet(?)) "
                + "WHERE column_name = 'day'").param(file).query(String.class).single();
        assertThat(days).isEqualTo(90);
        assertThat(total).isEqualTo(REF.totalRevenue());
        assertThat(type).isEqualTo("DATE");
    }

    @Test
    void shouldRefuseToOverwriteWithoutPermission() {
        exports.export("no-overwrite", ExportDataset.REVENUE_BY_CATEGORY, Source.PARQUET, true);

        assertThatThrownBy(() -> exports.export("no-overwrite", ExportDataset.REVENUE_BY_CATEGORY, Source.PARQUET, false))
                .isInstanceOf(ExportExistsException.class);
        assertThat(exports.export("no-overwrite", ExportDataset.REVENUE_BY_CATEGORY, Source.PARQUET, true).rows())
                .isEqualTo(4);
    }

    @Test
    void shouldListExportsWithoutTemporaryFiles() {
        exports.export("listed-one", ExportDataset.REVENUE_BY_COUNTRY, Source.PARQUET, true);

        assertThat(exports.list()).extracting(ExportResult::name).contains("listed-one")
                .allMatch(name -> !name.startsWith("."));
    }

    @Test
    void shouldReportMissingExport() {
        assertThatThrownBy(() -> exports.preview("does-not-exist", 5)).isInstanceOf(ExportNotFoundException.class);
    }
}

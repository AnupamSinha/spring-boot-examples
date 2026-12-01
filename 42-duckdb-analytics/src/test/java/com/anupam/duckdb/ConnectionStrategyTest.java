package com.anupam.duckdb;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.anupam.duckdb.cache.AnalyticsCacheService;
import com.anupam.duckdb.connection.DuckDbDataSource;
import com.anupam.duckdb.query.AnalyticsQueryService;
import com.anupam.duckdb.query.AnalyticsQueryService.GroupRevenue;
import com.anupam.duckdb.query.Dimension;
import com.anupam.duckdb.query.SortField;
import com.anupam.duckdb.query.Source;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** Connection strategy: one engine per process, duplicated connections, concurrent readers and one writer. */
class ConnectionStrategyTest extends AbstractDuckDbTest {

    @Autowired
    private DuckDbDataSource dataSource;
    @Autowired
    private AnalyticsQueryService queries;
    @Autowired
    private AnalyticsCacheService cache;

    @Test
    void shouldShareOneInMemoryDatabaseAcrossDuplicatedConnections() throws Exception {
        try (DuckDbDataSource db = new DuckDbDataSource(null, 2, false)) {
            try (Connection a = db.getConnection(); Statement s = a.createStatement()) {
                s.execute("CREATE TABLE t (x INTEGER)");
                s.execute("INSERT INTO t VALUES (1), (2), (3)");
            }
            try (Connection b = db.getConnection(); Statement s = b.createStatement();
                 ResultSet rs = s.executeQuery("SELECT sum(x) FROM t")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(6);
            }
        }
    }

    @Test
    void shouldIsolateIndependentInMemoryConnections() throws Exception {
        // Contrast: two separate DriverManager connections to "jdbc:duckdb:" are two databases.
        try (Connection a = java.sql.DriverManager.getConnection("jdbc:duckdb:");
             Connection b = java.sql.DriverManager.getConnection("jdbc:duckdb:")) {
            a.createStatement().execute("CREATE TABLE only_in_a (x INTEGER)");
            try (Statement s = b.createStatement()) {
                org.junit.jupiter.api.Assertions.assertThrows(SQLException.class,
                        () -> s.executeQuery("SELECT * FROM only_in_a"));
            }
        }
    }

    @Test
    void shouldKeepTheDatabaseAliveWhenADuplicateIsClosed() throws Exception {
        try (DuckDbDataSource db = new DuckDbDataSource(null, 0, false)) {
            Connection first = db.getConnection();
            first.createStatement().execute("CREATE TABLE keep (x INTEGER)");
            first.close();
            try (Connection second = db.getConnection(); Statement s = second.createStatement()) {
                s.execute("INSERT INTO keep VALUES (42)");
            }
        }
    }

    @Test
    void shouldAnswerConcurrentReadsConsistently() throws Exception {
        int threads = 16;
        int perThread = 25;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<Long>> tasks = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                Source source = t % 2 == 0 ? Source.PARQUET : Source.CSV;
                tasks.add(() -> {
                    long total = 0;
                    for (int i = 0; i < perThread; i++) {
                        List<GroupRevenue> rows = queries.revenueBy(source, Dimension.COUNTRY, SortField.KEY, "ASC", 10);
                        total += rows.stream().mapToLong(GroupRevenue::revenueCents).sum();
                    }
                    return total;
                });
            }
            for (Future<Long> f : pool.invokeAll(tasks)) {
                assertThat(f.get()).isEqualTo(REF.totalRevenue() * perThread);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void shouldServeConsistentCacheReadsWhileTheWriterRefreshes() throws Exception {
        long expected = cache.status().rows();
        ExecutorService pool = Executors.newFixedThreadPool(5);
        try {
            List<Future<Long>> readers = new ArrayList<>();
            for (int r = 0; r < 4; r++) {
                readers.add(pool.submit(() -> {
                    long seen = 0;
                    for (int i = 0; i < 30; i++) {
                        seen += cache.revenueByCountry().stream()
                                .mapToLong(c -> c.orders()).sum() == expected ? 1 : 0;
                    }
                    return seen;
                }));
            }
            Future<?> writer = pool.submit(() -> {
                for (int i = 0; i < 5; i++) {
                    cache.refresh();
                }
            });
            writer.get();
            for (Future<Long> reader : readers) {
                assertThat(reader.get()).isEqualTo(30);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(cache.status().rows()).isEqualTo(expected);
    }

    @Test
    void shouldSerialiseConcurrentRefreshes() throws Exception {
        long expected = cache.status().rows();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Long>> refreshes = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                refreshes.add(pool.submit(cache::refresh));
            }
            for (Future<Long> f : refreshes) {
                assertThat(f.get()).isEqualTo(expected);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void shouldHandOutIndependentConnections() throws Exception {
        try (Connection a = dataSource.getConnection(); Connection b = dataSource.getConnection()) {
            assertThat(a).isNotSameAs(b);
            a.setAutoCommit(false);
            assertThat(b.getAutoCommit()).isTrue();
        }
    }
}

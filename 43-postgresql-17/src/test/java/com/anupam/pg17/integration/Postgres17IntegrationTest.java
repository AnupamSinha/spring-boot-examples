package com.anupam.pg17.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.pg17.bulk.BulkImportService;
import com.anupam.pg17.bulk.BulkLoadException;
import com.anupam.pg17.bulk.ImportResult;
import com.anupam.pg17.bulk.PgCopyBulkLoader;
import com.anupam.pg17.events.EventSummary;
import com.anupam.pg17.events.JdbcEventRepository;
import com.anupam.pg17.events.OrderItemRow;
import com.anupam.pg17.info.CheckpointerStats;
import com.anupam.pg17.info.JdbcPgInfoRepository;
import com.anupam.pg17.info.UuidInfo;
import com.anupam.pg17.info.WaitEvent;
import com.anupam.pg17.inventory.InventoryItem;
import com.anupam.pg17.inventory.JdbcInventoryRepository;
import com.anupam.pg17.inventory.MergeRow;
import com.anupam.pg17.inventory.ShipmentLine;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs every SQL feature of the module against a real PostgreSQL 17 server. Skipped automatically
 * when Docker is unavailable. The schema comes from {@code sql/00-schema.sql}, the same file that
 * docker-compose mounts.
 */
@Testcontainers(disabledWithoutDocker = true)
class Postgres17IntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    static DriverManagerDataSource dataSource;
    static JdbcClient jdbc;

    JdbcInventoryRepository inventory;
    JdbcEventRepository events;
    JdbcPgInfoRepository info;

    @BeforeAll
    static void applySchema() throws Exception {
        dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword());
        jdbc = JdbcClient.create(dataSource);
        runScript("sql/00-schema.sql");
    }

    @BeforeEach
    void cleanTables() {
        jdbc.sql("TRUNCATE product_inventory, app_events, import_orders RESTART IDENTITY").update();
        inventory = new JdbcInventoryRepository(jdbc);
        events = new JdbcEventRepository(jdbc);
        info = new JdbcPgInfoRepository(jdbc);
    }

    private static void runScript(String relativePath) throws Exception {
        String sql = Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
        try (Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword()); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private void seedInventory(String sku, String name, int qty) {
        jdbc.sql("INSERT INTO product_inventory (sku, name, quantity) VALUES (?, ?, ?)")
                .param(sku).param(name).param(qty).update();
    }

    @Test
    void serverIsPostgres17() {
        int versionNum = jdbc.sql("SELECT current_setting('server_version_num')::int").query(Integer.class).single();
        assertThat(versionNum).isGreaterThanOrEqualTo(170000).isLessThan(180000);
    }

    // ---- MERGE ... RETURNING / WHEN NOT MATCHED BY SOURCE ----

    @Test
    void mergeReturningReportsInsertAndUpdate() {
        seedInventory("SKU-100", "Widget A", 20);

        List<MergeRow> rows = inventory.mergeShipment(List.of(
                new ShipmentLine("SKU-100", "Widget A", 50),
                new ShipmentLine("SKU-200", "Widget B", 30)), false);

        Map<String, MergeRow> bySku = rows.stream().collect(Collectors.toMap(MergeRow::sku, r -> r));
        assertThat(bySku).containsOnlyKeys("SKU-100", "SKU-200");
        assertThat(bySku.get("SKU-100").action()).isEqualTo("UPDATE");
        assertThat(bySku.get("SKU-100").quantity()).isEqualTo(70);
        assertThat(bySku.get("SKU-200").action()).isEqualTo("INSERT");
        assertThat(bySku.get("SKU-200").quantity()).isEqualTo(30);
        assertThat(inventory.findAll()).extracting(InventoryItem::sku).containsExactly("SKU-100", "SKU-200");
    }

    @Test
    void mergeWithoutPruneLeavesOtherRowsAlone() {
        seedInventory("SKU-EMPTY", "Sold out", 0);

        List<MergeRow> rows = inventory.mergeShipment(List.of(new ShipmentLine("SKU-1", "One", 1)), false);

        assertThat(rows).extracting(MergeRow::action).containsExactly("INSERT");
        assertThat(inventory.findAll()).extracting(InventoryItem::sku).containsExactly("SKU-1", "SKU-EMPTY");
    }

    @Test
    void notMatchedBySourceDeletesOnlyEmptyRowsMissingFromShipment() {
        seedInventory("SKU-EMPTY", "Sold out", 0);
        seedInventory("SKU-STOCKED", "Has stock", 7);

        List<MergeRow> rows = inventory.mergeShipment(List.of(new ShipmentLine("SKU-1", "One", 1)), true);

        Map<String, String> actions = rows.stream().collect(Collectors.toMap(MergeRow::sku, MergeRow::action));
        assertThat(actions).containsEntry("SKU-1", "INSERT").containsEntry("SKU-EMPTY", "DELETE")
                .doesNotContainKey("SKU-STOCKED");
        assertThat(inventory.findAll()).extracting(InventoryItem::sku).containsExactly("SKU-1", "SKU-STOCKED");
    }

    // ---- JSON_TABLE ----

    private static final String ORDER_1 = """
            {"event":"order_placed",
             "customer":{"id":8821,"tier":"gold","country":"SG"},
             "items":[{"sku":"A100","qty":2,"price":49.99},{"sku":"B200","qty":1,"price":12.50}],
             "payment":{"method":"card","status":"captured"}}""";

    private static final String ORDER_2 = """
            {"event":"order_placed",
             "customer":{"id":4410,"tier":"free","country":"US"},
             "items":[{"sku":"C300","qty":3,"price":8.00}],
             "payment":{"method":"paypal","status":"pending"},
             "coupon":"WELCOME10"}""";

    @Test
    void jsonTableFlattensItemsWithTypedColumns() {
        long first = events.insert(ORDER_1);
        events.insert(ORDER_2);
        events.insert("{\"event\":\"page_view\"}");

        List<OrderItemRow> rows = events.findOrderItems();

        assertThat(rows).hasSize(3);
        OrderItemRow a100 = rows.get(0);
        assertThat(a100.eventId()).isEqualTo(first);
        assertThat(a100.lineNo()).isEqualTo(1);
        assertThat(a100.sku()).isEqualTo("A100");
        assertThat(a100.qty()).isEqualTo(2);
        assertThat(a100.price()).isEqualByComparingTo(new BigDecimal("49.99"));
        assertThat(a100.lineTotal()).isEqualByComparingTo(new BigDecimal("99.98"));
        assertThat(rows.get(1).lineNo()).isEqualTo(2);
        assertThat(rows.get(2).sku()).isEqualTo("C300");
    }

    @Test
    void jsonTableSummaryUsesDefaultOnEmptyAndNullForMissing() {
        events.insert(ORDER_1);
        events.insert(ORDER_2);
        events.insert("{\"event\":\"page_view\"}");

        List<EventSummary> rows = events.findSummaries();

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).customerId()).isEqualTo(8821L);
        assertThat(rows.get(0).tier()).isEqualTo("gold");
        assertThat(rows.get(0).payStatus()).isEqualTo("captured");
        assertThat(rows.get(0).coupon()).isEqualTo("NONE");
        assertThat(rows.get(1).coupon()).isEqualTo("WELCOME10");
        assertThat(rows.get(2).event()).isEqualTo("page_view");
        assertThat(rows.get(2).customerId()).isNull();
        assertThat(rows.get(2).coupon()).isEqualTo("NONE");
    }

    // ---- COPY ... ON_ERROR ignore ----

    private BulkImportService importService() {
        return new BulkImportService(new PgCopyBulkLoader(dataSource));
    }

    @Test
    void copyOnErrorIgnoreSkipsRowsWithUnconvertibleValues() {
        String csv = """
                order_id,customer_id,total,status
                1,10,19.99,NEW
                2,abc,5.00,NEW
                3,30,not-a-number,PAID
                4,40,7.50,PAID
                """;

        ImportResult result = importService().importOrders(csv);

        assertThat(result.rowsLoaded()).isEqualTo(2);
        List<Long> ids = jdbc.sql("SELECT order_id FROM import_orders ORDER BY order_id").query(Long.class).list();
        assertThat(ids).containsExactly(1L, 4L);
    }

    @Test
    void copyOnErrorIgnoreDoesNotCoverConstraintViolations() {
        jdbc.sql("INSERT INTO import_orders (order_id, customer_id, total, status) VALUES (1, 1, 1, 'OLD')").update();
        String csv = """
                order_id,customer_id,total,status
                2,20,1.00,NEW
                1,10,2.00,DUP
                """;

        assertThatThrownBy(() -> importService().importOrders(csv)).isInstanceOf(BulkLoadException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM import_orders").query(Long.class).single()).isEqualTo(1L);
    }

    // ---- UUID functions and monitoring views ----

    @Test
    void uuidExtractFunctions() {
        UuidInfo v1 = info.inspectUuid("C232AB00-9414-11EC-B3C8-9F6BDECED846");
        assertThat(v1.version()).isEqualTo(1);
        assertThat(v1.timestamp()).isNotNull();

        String random = jdbc.sql("SELECT gen_random_uuid()::text").query(String.class).single();
        UuidInfo v4 = info.inspectUuid(random);
        assertThat(v4.version()).isEqualTo(4);
        assertThat(v4.timestamp()).isNull();
    }

    @Test
    void checkpointerViewIsReadable() {
        CheckpointerStats stats = info.checkpointer();
        assertThat(stats.numTimed()).isGreaterThanOrEqualTo(0);
        assertThat(stats.numRequested()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void waitEventsViewDescribesClientRead() {
        List<WaitEvent> rows = info.waitEvents("ClientRead");
        assertThat(rows).isNotEmpty();
        assertThat(rows.get(0).description()).isNotBlank();
        assertThat(info.waitEvents(null)).isNotEmpty();
    }

    // ---- the plain SQL files ----

    @Test
    void sqlExampleFilesRunWithoutError() throws Exception {
        for (String file : List.of(
                "sql/10-merge-returning.sql",
                "sql/11-merge-not-matched-by-source.sql",
                "sql/20-json-table.sql",
                "sql/21-json-table-nested.sql",
                "sql/22-json-table-defaults.sql",
                "sql/40-uuid-functions.sql",
                "sql/50-monitoring-views.sql",
                "sql/60-maintain-privilege.sql",
                "sql/61-transaction-timeout.sql")) {
            runScript(file);
        }
    }
}

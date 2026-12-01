package com.anupam.pg17.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Checks the text of the generated MERGE statement without a database. This does not prove that
 * PostgreSQL accepts it; the Testcontainers test does that when Docker is available.
 */
class MergeSqlShapeTest {

    @Test
    void containsReturningWithMergeActionAndQualifiedColumns() {
        String sql = JdbcInventoryRepository.buildMergeSql(1, false);

        assertThat(sql).startsWith("MERGE INTO product_inventory AS target USING");
        assertThat(sql).contains("RETURNING merge_action() AS action, target.sku AS sku");
        assertThat(sql).doesNotContain("NOT MATCHED BY SOURCE");
    }

    @Test
    void pruneAddsNotMatchedBySourceDeleteBeforeReturning() {
        String sql = JdbcInventoryRepository.buildMergeSql(1, true);

        int prune = sql.indexOf("WHEN NOT MATCHED BY SOURCE AND target.quantity = 0 THEN DELETE");
        assertThat(prune).isPositive();
        assertThat(prune).isLessThan(sql.indexOf("RETURNING"));
    }

    @Test
    void generatesOneValuesTuplePerLine() {
        String sql = JdbcInventoryRepository.buildMergeSql(3, false);

        for (int i = 0; i < 3; i++) {
            assertThat(sql).contains(":sku" + i).contains(":name" + i).contains(":qty" + i);
        }
        assertThat(sql).doesNotContain(":sku3");
    }

    @Test
    void neverInlinesValues() {
        String sql = JdbcInventoryRepository.buildMergeSql(2, true);

        assertThat(sql).doesNotContain("'");
    }
}

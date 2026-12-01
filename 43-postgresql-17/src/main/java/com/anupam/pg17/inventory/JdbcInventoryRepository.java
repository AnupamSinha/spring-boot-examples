package com.anupam.pg17.inventory;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@link InventoryRepository} backed by {@link JdbcClient}. The MERGE statement is built from fixed
 * text plus generated parameter names ({@code sku0}, {@code name0}, ...); user values are only ever
 * bound as parameters.
 *
 * @author Anupam
 */
@Repository
public class JdbcInventoryRepository implements InventoryRepository {

    private static final RowMapper<MergeRow> MERGE_ROW = (rs, i) -> new MergeRow(
            rs.getString("action"),
            rs.getString("sku"),
            rs.getString("name"),
            rs.getInt("quantity"));

    private static final RowMapper<InventoryItem> ITEM = (rs, i) -> new InventoryItem(
            rs.getString("sku"),
            rs.getString("name"),
            rs.getInt("quantity"),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    /**
     * Creates the repository.
     *
     * @param jdbc JDBC client
     */
    public JdbcInventoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<MergeRow> mergeShipment(List<ShipmentLine> lines, boolean pruneEmpty) {
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("at least one shipment line is required");
        }
        JdbcClient.StatementSpec spec = jdbc.sql(buildMergeSql(lines.size(), pruneEmpty));
        for (int i = 0; i < lines.size(); i++) {
            ShipmentLine line = lines.get(i);
            spec = spec.param("sku" + i, line.sku())
                    .param("name" + i, line.name())
                    .param("qty" + i, line.quantity());
        }
        return spec.query(MERGE_ROW).list();
    }

    @Override
    public List<InventoryItem> findAll() {
        return jdbc.sql("SELECT sku, name, quantity, updated_at FROM product_inventory ORDER BY sku")
                .query(ITEM)
                .list();
    }

    /**
     * Builds the MERGE statement for the given number of source lines. Package-private so that the
     * statement shape can be checked without a database.
     *
     * @param lineCount  number of source lines, at least 1
     * @param pruneEmpty whether to add the {@code WHEN NOT MATCHED BY SOURCE} delete clause
     * @return SQL with named parameters {@code sku0, name0, qty0, sku1, ...}
     */
    static String buildMergeSql(int lineCount, boolean pruneEmpty) {
        StringBuilder values = new StringBuilder();
        for (int i = 0; i < lineCount; i++) {
            if (i > 0) {
                values.append(", ");
            }
            values.append("(CAST(:sku").append(i).append(" AS text), CAST(:name").append(i)
                    .append(" AS text), CAST(:qty").append(i).append(" AS integer))");
        }
        StringBuilder sql = new StringBuilder()
                .append("MERGE INTO product_inventory AS target ")
                .append("USING (SELECT * FROM (VALUES ").append(values)
                .append(") AS v (sku, name, quantity)) AS source ")
                .append("ON target.sku = source.sku ")
                .append("WHEN MATCHED THEN UPDATE SET ")
                .append("quantity = target.quantity + source.quantity, name = source.name, updated_at = now() ")
                .append("WHEN NOT MATCHED THEN INSERT (sku, name, quantity) ")
                .append("VALUES (source.sku, source.name, source.quantity) ");
        if (pruneEmpty) {
            sql.append("WHEN NOT MATCHED BY SOURCE AND target.quantity = 0 THEN DELETE ");
        }
        sql.append("RETURNING merge_action() AS action, target.sku AS sku, target.name AS name, ")
                .append("target.quantity AS quantity");
        return sql.toString();
    }
}

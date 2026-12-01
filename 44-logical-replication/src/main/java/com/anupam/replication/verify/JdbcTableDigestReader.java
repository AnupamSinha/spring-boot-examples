package com.anupam.replication.verify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * {@link TableDigestReader} for PostgreSQL. The checksum is the sum, over all rows, of the first 64 bits of
 * {@code md5(row::text)}; it does not depend on row order. The row text depends on column order and on a few
 * session settings, so the settings are pinned inside a read-only transaction. The same expression is used
 * by scripts/sql/08-checksums.sql.
 *
 * <p>The digest of one table is a single statement and therefore a consistent snapshot of that table, but two
 * databases are never read at the same instant. Compare them only while writes are stopped or after catch-up.
 */
public class JdbcTableDigestReader implements TableDigestReader {

    private final DataSource dataSource;

    /**
     * Creates the reader.
     *
     * @param dataSource the database to read, bound directly (not the routing DataSource)
     */
    public JdbcTableDigestReader(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Optional<TableDigest> read(TableSpec table) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            connection.setReadOnly(true);
            try {
                try (Statement settings = connection.createStatement()) {
                    settings.execute("SET LOCAL TimeZone = 'UTC'");
                    settings.execute("SET LOCAL DateStyle = 'ISO, MDY'");
                    settings.execute("SET LOCAL IntervalStyle = 'postgres'");
                    settings.execute("SET LOCAL bytea_output = 'hex'");
                    settings.execute("SET LOCAL extra_float_digits = 1");
                }
                if (!exists(connection, table)) {
                    return Optional.empty();
                }
                // Identifiers are validated by TableSpec; quoting is still applied.
                String sql = "SELECT count(*) AS n, "
                        + "coalesce(sum(('x' || substr(md5(t::text), 1, 16))::bit(64)::bigint::numeric), 0)::text AS h "
                        + "FROM \"" + table.schema() + "\".\"" + table.name() + "\" AS t";
                try (Statement statement = connection.createStatement();
                     ResultSet rs = statement.executeQuery(sql)) {
                    rs.next();
                    return Optional.of(new TableDigest(rs.getLong("n"), rs.getString("h")));
                }
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("Cannot read digest of " + table.qualified(), e);
        }
    }

    private static boolean exists(Connection connection, TableSpec table) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT to_regclass(?) IS NOT NULL")) {
            ps.setString(1, "\"" + table.schema() + "\".\"" + table.name() + "\"");
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }
}

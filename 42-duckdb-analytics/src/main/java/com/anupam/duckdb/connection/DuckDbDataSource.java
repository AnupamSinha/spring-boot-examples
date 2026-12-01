package com.anupam.duckdb.connection;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

import org.duckdb.DuckDBConnection;
import org.springframework.jdbc.datasource.AbstractDataSource;

/**
 * A {@link javax.sql.DataSource} for an embedded DuckDB database.
 *
 * <p>DuckDB runs inside the JVM. All connections of one database share a single engine instance
 * with its own native thread pool, so a classic pool of independent connections is the wrong
 * model. This class opens <b>one</b> root connection when it is created and hands out
 * {@link DuckDBConnection#duplicate()} copies. Each call to {@link #getConnection()} returns a
 * cheap, independent connection (own transaction, own statements) to the same database
 * instance. Closing a duplicate does not close the database; {@link #close()} closes the root
 * connection, which shuts the database down (and checkpoints it for file databases).
 *
 * <p>Concurrency rules of the engine, as documented by DuckDB: within one process, many
 * connections can read concurrently and a single transaction at a time may write to the same
 * rows. Across processes a database file allows either one read-write process or any number of
 * read-only processes. A single query already uses all configured worker threads, so adding
 * connections does not add parallelism.
 *
 * <p>For a private in-memory database ({@code jdbc:duckdb:}) {@code duplicate()} is the only way
 * to reach the same data from a second connection, which is why it is used for both modes.
 *
 * <p>Result streaming ({@code jdbc_stream_results}) is enabled so large result sets are fetched
 * lazily instead of being materialised by the driver. A streaming result must be consumed or
 * closed before the same connection runs another statement; because every caller gets its own
 * connection this holds naturally.
 */
public class DuckDbDataSource extends AbstractDataSource implements AutoCloseable {

    private final DuckDBConnection root;
    private final String url;

    /**
     * Opens the database.
     *
     * @param path     database file, or {@code null}/blank for an in-memory database
     * @param threads  number of DuckDB worker threads; values {@code <= 0} keep the default
     * @param readOnly open the file read-only
     * @throws IllegalStateException if the database cannot be opened
     */
    public DuckDbDataSource(String path, int threads, boolean readOnly) {
        boolean inMemory = path == null || path.isBlank();
        this.url = inMemory ? "jdbc:duckdb:" : "jdbc:duckdb:" + path;
        Properties props = new Properties();
        props.setProperty("jdbc_stream_results", "true");
        if (threads > 0) {
            props.setProperty("threads", Integer.toString(threads));
        }
        if (readOnly) {
            props.setProperty("duckdb.read_only", "true");
        }
        try {
            if (!inMemory) {
                Path parent = Path.of(path).toAbsolutePath().getParent();
                if (parent != null && !readOnly) {
                    Files.createDirectories(parent);
                }
            }
            this.root = (DuckDBConnection) DriverManager.getConnection(url, props);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot open DuckDB database " + url, e);
        }
    }

    /**
     * Returns a new connection to the shared database instance. The caller must close it.
     *
     * @return a duplicate of the root connection
     * @throws SQLException if the root connection is closed
     */
    @Override
    public Connection getConnection() throws SQLException {
        synchronized (root) {
            return root.duplicate();
        }
    }

    /**
     * Not supported: DuckDB has no user accounts.
     *
     * @param username ignored
     * @param password ignored
     * @return never returns normally
     * @throws SQLException always
     */
    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLException("DuckDB does not support credentials; use getConnection()");
    }

    /**
     * The JDBC URL used to open the database, for logging.
     *
     * @return the URL
     */
    public String url() {
        return url;
    }

    /** Closes the root connection. The database stops when its last connection is closed. */
    @Override
    public void close() {
        try {
            root.close();
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot close DuckDB root connection", e);
        }
    }
}

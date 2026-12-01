package com.anupam.pg17.bulk;

import java.io.IOException;
import java.io.StringReader;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.postgresql.PGConnection;
import org.springframework.stereotype.Component;

/**
 * {@link CsvBulkLoader} using {@code COPY ... FROM STDIN} through pgjdbc's {@code CopyManager}. The
 * data travels over the JDBC connection, so no file has to exist on the database server.
 *
 * @author Anupam
 */
@Component
public class PgCopyBulkLoader implements CsvBulkLoader {

    /** The COPY statement, identical to {@code sql/30-copy-on-error.sql} apart from the data source. */
    static final String COPY_SQL = "COPY import_orders (order_id, customer_id, total, status) FROM STDIN "
            + "WITH (FORMAT csv, HEADER true, ON_ERROR ignore, LOG_VERBOSITY verbose)";

    private final DataSource dataSource;

    /**
     * Creates the loader.
     *
     * @param dataSource pooled data source
     */
    public PgCopyBulkLoader(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public ImportResult load(String csv) {
        try (Connection connection = dataSource.getConnection()) {
            PGConnection pg = connection.unwrap(PGConnection.class);
            connection.clearWarnings();
            long rows = pg.getCopyAPI().copyIn(COPY_SQL, new StringReader(csv));
            List<String> notices = new ArrayList<>();
            for (SQLWarning w = connection.getWarnings(); w != null; w = w.getNextWarning()) {
                notices.add(w.getMessage());
            }
            connection.clearWarnings();
            return new ImportResult(rows, notices);
        } catch (SQLException | IOException e) {
            throw new BulkLoadException(e.getMessage(), e);
        }
    }
}

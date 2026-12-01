package com.anupam.duckdb.export;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.anupam.duckdb.config.DuckDbProperties;
import com.anupam.duckdb.connection.DuckDbDataSource;
import com.anupam.duckdb.data.SampleDataService;
import com.anupam.duckdb.query.InvalidRequestException;
import com.anupam.duckdb.query.Source;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Exports query results to Parquet files and reads them back, confined to one directory.
 *
 * <p>Path safety:
 * <ul>
 *   <li>The client supplies only a <em>name</em>. It must match {@code [A-Za-z0-9][A-Za-z0-9_-]{0,63}},
 *       so it cannot contain separators, dots, drive letters or {@code ..}.</li>
 *   <li>The file is always {@code <export-dir>/<name>.parquet}. After resolving, the normalised
 *       path is checked to be a direct child of the export directory, and symbolic links are
 *       refused.</li>
 *   <li>The path reaches DuckDB as a bound parameter, never as SQL text.</li>
 *   <li>Writes go to a temporary file in the same directory and are moved into place atomically.</li>
 * </ul>
 */
@Service
public class ExportService {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");
    private static final String EXTENSION = ".parquet";

    private final DuckDbDataSource dataSource;
    private final JdbcClient duck;
    private final SampleDataService data;
    private final Path exportDir;

    /**
     * Creates the service and the export directory.
     *
     * @param dataSource       DuckDB data source (for {@code COPY})
     * @param duckDbJdbcClient JDBC client over DuckDB (for reads)
     * @param data             locator for the sample files
     * @param props            application settings
     */
    public ExportService(DuckDbDataSource dataSource, JdbcClient duckDbJdbcClient, SampleDataService data,
                         DuckDbProperties props) {
        this.dataSource = dataSource;
        this.duck = duckDbJdbcClient;
        this.data = data;
        this.exportDir = props.exportDir().toAbsolutePath().normalize();
        try {
            Files.createDirectories(exportDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create export directory " + exportDir, e);
        }
    }

    /**
     * Writes a dataset to {@code <export-dir>/<name>.parquet}.
     *
     * @param name      file name without extension, validated against a strict pattern
     * @param dataset   which result to export
     * @param source    which sample file to compute it from
     * @param overwrite whether an existing export with the same name may be replaced
     * @return a description of the written file
     * @throws InvalidRequestException if the name is not allowed
     * @throws ExportExistsException   if the file exists and {@code overwrite} is false
     */
    public ExportResult export(String name, ExportDataset dataset, Source source, boolean overwrite) {
        Path target = resolve(name);
        if (Files.exists(target) && !overwrite) {
            throw new ExportExistsException("Export '" + name + "' already exists; pass overwrite=true to replace it");
        }
        Path tmp = exportDir.resolve(".tmp-" + UUID.randomUUID() + EXTENSION);
        String sql = "COPY (" + dataset.sql(source.relation()) + ") TO ? (FORMAT PARQUET, COMPRESSION zstd)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, data.path(source).toString());
            ps.setString(2, tmp.toString());
            ps.execute();
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (SQLException e) {
            throw new IllegalStateException("DuckDB export failed", e);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot move export into place", e);
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // best effort cleanup of a temporary file
            }
        }
        return describe(name, target);
    }

    /**
     * Lists the exports in the export directory.
     *
     * @return exports ordered by name
     */
    public List<ExportResult> list() {
        try (Stream<Path> files = Files.list(exportDir)) {
            return files.filter(p -> p.getFileName().toString().endsWith(EXTENSION))
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .map(p -> {
                        String file = p.getFileName().toString();
                        return describe(file.substring(0, file.length() - EXTENSION.length()), p);
                    })
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + exportDir, e);
        }
    }

    /**
     * Reads the first rows of an export back through {@code read_parquet}.
     *
     * @param name  export name
     * @param limit maximum rows, 1..1000
     * @return rows as column-name to value maps
     * @throws InvalidRequestException if the name or limit is not allowed
     * @throws ExportNotFoundException if no such export exists
     */
    public List<Map<String, Object>> preview(String name, int limit) {
        if (limit < 1 || limit > 1000) {
            throw new InvalidRequestException("limit must be between 1 and 1000");
        }
        Path file = resolve(name);
        if (!Files.isRegularFile(file)) {
            throw new ExportNotFoundException("Export '" + name + "' does not exist");
        }
        return duck.sql("SELECT * FROM read_parquet(?) LIMIT ?")
                .param(file.toString())
                .param(limit)
                .query()
                .listOfRows();
    }

    /**
     * Maps an export name to its file, enforcing the directory confinement.
     *
     * @param name export name from a client
     * @return the absolute file path inside the export directory
     * @throws InvalidRequestException if the name is not allowed or the path would leave the directory
     */
    public Path resolve(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new InvalidRequestException(
                    "Invalid export name. Use 1-64 letters, digits, '_' or '-', starting with a letter or digit");
        }
        Path file = exportDir.resolve(name + EXTENSION).normalize();
        if (!exportDir.equals(file.getParent())) {
            throw new InvalidRequestException("Invalid export name");
        }
        if (Files.isSymbolicLink(file)) {
            throw new InvalidRequestException("Invalid export name");
        }
        return file;
    }

    /**
     * The fixed export directory.
     *
     * @return absolute, normalised path
     */
    public Path exportDir() {
        return exportDir;
    }

    private ExportResult describe(String name, Path file) {
        try {
            long rows = duck.sql("SELECT count(*) FROM read_parquet(?)").param(file.toString())
                    .query(Long.class).single();
            return new ExportResult(name, file.getFileName().toString(), rows, Files.size(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Description of an export file.
     *
     * @param name  export name
     * @param file  file name inside the export directory
     * @param rows  number of rows stored in the file
     * @param bytes file size in bytes
     */
    public record ExportResult(String name, String file, long rows, long bytes) {
    }

    /** Thrown when an export would overwrite an existing file without permission. Mapped to HTTP 409. */
    public static class ExportExistsException extends RuntimeException {
        /**
         * Creates the exception.
         *
         * @param message explanation
         */
        public ExportExistsException(String message) {
            super(message);
        }
    }

    /** Thrown when an export does not exist. Mapped to HTTP 404. */
    public static class ExportNotFoundException extends RuntimeException {
        /**
         * Creates the exception.
         *
         * @param message explanation
         */
        public ExportNotFoundException(String message) {
            super(message);
        }
    }
}

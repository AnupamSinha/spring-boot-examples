package com.anupam.duckdb.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration under the {@code duckdb.*} prefix.
 *
 * @param path       DuckDB database file; empty means a private in-memory database
 * @param threads    native worker threads per DuckDB instance; 0 keeps DuckDB's default (CPU cores)
 * @param readOnly   open the database file read-only (requires an existing file)
 * @param dataDir    directory that holds the generated sample files
 * @param exportDir  the only directory the export API writes to and reads from
 * @param sample     sample dataset settings
 * @param cache      OLTP to DuckDB cache settings
 */
@ConfigurationProperties(prefix = "duckdb")
public record DuckDbProperties(
        @DefaultValue("") String path,
        @DefaultValue("0") int threads,
        @DefaultValue("false") boolean readOnly,
        @DefaultValue("./data") Path dataDir,
        @DefaultValue("./data/exports") Path exportDir,
        @DefaultValue Sample sample,
        @DefaultValue Cache cache) {

    /**
     * Sample dataset settings.
     *
     * @param rows              number of generated orders
     * @param maxRows           upper bound accepted by the generate endpoint
     * @param generateOnStartup whether the files are (re)generated when the application starts
     */
    public record Sample(
            @DefaultValue("100000") int rows,
            @DefaultValue("5000000") int maxRows,
            @DefaultValue("true") boolean generateOnStartup) {
    }

    /**
     * Cache settings.
     *
     * @param refreshInterval delay between refreshes (also used as the initial delay)
     */
    public record Cache(@DefaultValue("PT15M") Duration refreshInterval) {
    }
}

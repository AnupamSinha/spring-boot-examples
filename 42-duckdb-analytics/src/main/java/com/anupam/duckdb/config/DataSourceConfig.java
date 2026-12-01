package com.anupam.duckdb.config;

import javax.sql.DataSource;

import com.anupam.duckdb.connection.DuckDbDataSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Wires the two data sources of the application and keeps them apart.
 *
 * <p>The OLTP side is an in-memory H2 database (a stand-in for PostgreSQL) and is the
 * {@link Primary} data source. The analytical side is DuckDB and is only injected by name, so an
 * analytical query can never run against the OLTP database by accident, or the other way round.
 */
@Configuration
@EnableConfigurationProperties(DuckDbProperties.class)
public class DataSourceConfig {

    /**
     * The embedded DuckDB database.
     *
     * @param props DuckDB settings
     * @return the data source; closed on context shutdown
     */
    @Bean(destroyMethod = "close")
    public DuckDbDataSource duckDbDataSource(DuckDbProperties props) {
        return new DuckDbDataSource(props.path(), props.threads(), props.readOnly());
    }

    /**
     * JDBC client over DuckDB.
     *
     * @param duckDbDataSource the DuckDB data source
     * @return the client
     */
    @Bean
    public JdbcClient duckDbJdbcClient(DuckDbDataSource duckDbDataSource) {
        return JdbcClient.create(duckDbDataSource);
    }

    /**
     * The simulated OLTP database.
     *
     * @return an in-memory H2 data source
     */
    @Bean
    @Primary
    public DataSource oltpDataSource() {
        return DataSourceBuilder.create()
                .url("jdbc:h2:mem:oltp;DB_CLOSE_DELAY=-1")
                .username("sa")
                .password("")
                .build();
    }

    /**
     * JDBC client over the OLTP database.
     *
     * @param oltpDataSource the OLTP data source
     * @return the client
     */
    @Bean
    public JdbcClient oltpJdbcClient(DataSource oltpDataSource) {
        return JdbcClient.create(oltpDataSource);
    }
}

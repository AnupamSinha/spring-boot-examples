package com.anupam.clickhouse.schema;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Applies {@code clickhouse/schema.sql} one statement at a time. All statements use
 * {@code IF NOT EXISTS}, so running it on every start is safe.
 */
public class SchemaInitializer {

    /** Classpath location of the schema script. */
    public static final String DEFAULT_SCRIPT = "clickhouse/schema.sql";

    private static final Logger log = LoggerFactory.getLogger(SchemaInitializer.class);

    private final JdbcTemplate jdbc;
    private final Resource script;

    /** Creates an initializer for the default script. */
    public SchemaInitializer(JdbcTemplate jdbc) {
        this(jdbc, new ClassPathResource(DEFAULT_SCRIPT));
    }

    /** Creates an initializer for the given script. */
    public SchemaInitializer(JdbcTemplate jdbc, Resource script) {
        this.jdbc = jdbc;
        this.script = script;
    }

    /** Reads the script and executes every statement. */
    public void initialize() {
        List<String> statements = SqlScriptSplitter.split(read());
        for (String statement : statements) {
            jdbc.execute(statement);
        }
        log.info("Applied {} ClickHouse schema statements from {}", statements.size(), script);
    }

    /** Returns the statements of the script without executing them. */
    public List<String> statements() {
        return SqlScriptSplitter.split(read());
    }

    private String read() {
        try {
            return script.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + script, e);
        }
    }
}

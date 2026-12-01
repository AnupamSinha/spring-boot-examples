package com.anupam.clickhouse.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Static checks on the schema script and the statement splitter. No database involved. */
class SchemaScriptTest {

    private final List<String> statements = new SchemaInitializer(new JdbcTemplate()).statements();

    @Test
    void splitterHandlesCommentsQuotesAndTrailingText() {
        List<String> parts = SqlScriptSplitter.split("""
                -- leading comment; with a semicolon
                SELECT 'a;b', 'it''s';  /* block; comment */
                SELECT 2 -- trailing; comment
                ;
                SELECT 3
                """);

        assertThat(parts).containsExactly("SELECT 'a;b', 'it''s'", "SELECT 2", "SELECT 3");
    }

    @Test
    void splitterIgnoresBlankStatements() {
        assertThat(SqlScriptSplitter.split(" ;; \n ; ")).isEmpty();
    }

    @Test
    void schemaHasTheExpectedStatementsInDependencyOrder() {
        assertThat(statements).hasSize(5);
        assertThat(statements.get(0)).startsWith("CREATE TABLE IF NOT EXISTS events\n");
        assertThat(statements.get(1)).startsWith("CREATE TABLE IF NOT EXISTS events_daily_by_country\n");
        assertThat(statements.get(2)).startsWith("CREATE MATERIALIZED VIEW IF NOT EXISTS events_daily_by_country_mv");
        assertThat(statements.get(3)).startsWith("CREATE TABLE IF NOT EXISTS events_daily_agg\n");
        assertThat(statements.get(4)).startsWith("CREATE MATERIALIZED VIEW IF NOT EXISTS events_daily_agg_mv");
    }

    @Test
    void everyStatementIsIdempotent() {
        assertThat(statements).allSatisfy(s -> assertThat(s).contains("IF NOT EXISTS"));
    }

    @Test
    void eventsTableUsesTheDocumentedMergeTreeClauses() {
        String ddl = statements.get(0);
        assertThat(ddl)
                .contains("ENGINE = MergeTree")
                .contains("PARTITION BY toYYYYMM(event_time)")
                .contains("ORDER BY (event_type, toDate(event_time), user_id)")
                .contains("TTL event_time + INTERVAL 180 DAY")
                .contains("LowCardinality(String)")
                .contains("CODEC(")
                .contains("TYPE set(100)")
                .contains("TYPE bloom_filter(0.01)")
                .contains("TYPE minmax");
    }

    @Test
    void distinctUsersAreStoredAsAggregateStateNotAsASummedNumber() {
        String summing = statements.get(1);
        assertThat(summing).contains("ENGINE = SummingMergeTree").doesNotContain("unique_users");

        String agg = statements.get(3);
        assertThat(agg).contains("ENGINE = AggregatingMergeTree").contains("AggregateFunction(uniq, UInt64)");
        assertThat(statements.get(4)).contains("uniqState(user_id)").contains("TO events_daily_agg");
    }

    @Test
    void materializedViewsNameEveryOutputColumnLikeTheTargetTable() {
        // ClickHouse maps materialized view output to the target table by column name.
        assertThat(statements.get(2)).contains("AS day").contains("AS country")
                .contains("AS event_count").contains("AS total_revenue");
        assertThat(statements.get(4)).contains("AS day").contains("AS country").contains("AS unique_users");
    }
}

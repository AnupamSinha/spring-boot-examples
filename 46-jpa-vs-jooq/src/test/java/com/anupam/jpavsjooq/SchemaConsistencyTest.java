package com.anupam.jpavsjooq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.anupam.jpavsjooq.jooq.generated.DefaultSchema;
import com.anupam.jpavsjooq.jooq.generated.Tables;
import java.util.List;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.Table;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The jOOQ classes are generated from {@code schema.sql} during the Maven build; this checks
 * that they match the database the application actually runs on. Hibernate's own check is
 * {@code ddl-auto: validate}, which fails context startup if an entity does not match.
 */
class SchemaConsistencyTest extends AbstractIntegrationTest {

    @Autowired
    DSLContext dsl;

    @Test
    void generatedTablesExistWithTheExpectedColumns() {
        List<String> names = DefaultSchema.DEFAULT_SCHEMA.getTables().stream().map(Table::getName).toList();
        assertThat(names).containsExactlyInAnyOrder("CUSTOMERS", "ORDERS", "ORDER_ITEMS", "ORDERS_BATCHED");
        assertThat(Tables.ORDERS.fields()).extracting(f -> f.getName())
                .containsExactlyInAnyOrder("ID", "CUSTOMER_ID", "STATUS", "TOTAL_CENTS", "CREATED_AT", "VERSION");
    }

    @Test
    void everyGeneratedTableCanBeQueriedAgainstTheRealDatabase() {
        for (Table<?> table : DefaultSchema.DEFAULT_SCHEMA.getTables()) {
            assertThatCode(() -> dsl.selectFrom(table).limit(1).fetch())
                    .as(table.getName()).doesNotThrowAnyException();
        }
    }

    @Test
    void jooqIsConfiguredForH2() {
        assertThat(dsl.dialect().family()).isEqualTo(SQLDialect.H2);
    }
}

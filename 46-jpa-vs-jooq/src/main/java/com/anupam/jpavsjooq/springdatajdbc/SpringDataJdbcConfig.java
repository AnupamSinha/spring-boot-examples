package com.anupam.jpavsjooq.springdatajdbc;

import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.core.convert.JdbcCustomConversions;
import org.springframework.data.jdbc.core.mapping.JdbcMappingContext;
import org.springframework.data.jdbc.repository.config.AbstractJdbcConfiguration;
import org.springframework.data.relational.RelationalManagedTypes;
import org.springframework.data.relational.core.mapping.NamingStrategy;

/**
 * Turns off identifier force-quoting in Spring Data JDBC. By default it quotes every table and
 * column name in the case it derives from the Java name ({@code "orders"}). The schema in
 * {@code schema.sql} uses unquoted names, which H2 stores in upper case, so a quoted lower-case
 * name would not match. On PostgreSQL, which folds unquoted names to lower case, the default
 * happens to work.
 *
 * @author Anupam
 */
@Configuration(proxyBeanMethods = false)
public class SpringDataJdbcConfig extends AbstractJdbcConfiguration {

    /**
     * Creates the mapping context with force-quoting disabled.
     *
     * @param namingStrategy    optional custom naming strategy
     * @param customConversions custom conversions
     * @param managedTypes      the aggregate types found by scanning
     * @return the mapping context
     */
    @Bean
    @Override
    public JdbcMappingContext jdbcMappingContext(Optional<NamingStrategy> namingStrategy,
                                                 JdbcCustomConversions customConversions,
                                                 RelationalManagedTypes managedTypes) {
        JdbcMappingContext context = super.jdbcMappingContext(namingStrategy, customConversions, managedTypes);
        context.setForceQuote(false);
        return context;
    }
}

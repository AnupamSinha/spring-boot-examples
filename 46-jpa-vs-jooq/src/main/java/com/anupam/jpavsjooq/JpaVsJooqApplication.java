package com.anupam.jpavsjooq;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Spring Boot application entry point for the JPA vs jOOQ vs JDBC comparison.
 * <p>
 * One small domain (customers, orders, order items) is implemented four times behind the same
 * {@link com.anupam.jpavsjooq.domain.OrderService} interface: Spring Data JPA, jOOQ, JdbcClient
 * and Spring Data JDBC. All four share one H2 DataSource.
 * </p>
 *
 * @author Anupam
 */
@SpringBootApplication
public class JpaVsJooqApplication {

    /**
     * Application entry point. The default time zone is pinned to UTC so that month buckets in
     * the reporting queries do not depend on the machine the application runs on.
     *
     * @param args command-line arguments
     */
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(JpaVsJooqApplication.class, args);
    }
}

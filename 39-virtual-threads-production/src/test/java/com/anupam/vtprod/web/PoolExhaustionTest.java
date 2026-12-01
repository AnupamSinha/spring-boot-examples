package com.anupam.vtprod.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** A pool of one connection with a short timeout, held by the test, forces exhaustion. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.hikari.maximum-pool-size=1",
        "spring.datasource.hikari.minimum-idle=1",
        "spring.datasource.hikari.connection-timeout=250",
        "app.retry-after-seconds=7"
})
class PoolExhaustionTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private DataSource dataSource;

    @Test
    void returnsOrderWhenPoolHasAFreeConnection() {
        ResponseEntity<String> response = rest.getForEntity("/api/orders/1", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("first order");
    }

    @Test
    void returns503WithRetryAfterWhenPoolIsExhausted() throws Exception {
        try (Connection held = dataSource.getConnection()) {
            ResponseEntity<String> response = rest.getForEntity("/api/orders/1", String.class);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("7");
            assertThat(held.isValid(1)).isTrue();
        }
        // Connection released: the endpoint recovers.
        assertThat(rest.getForEntity("/api/orders/1", String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void usesTinyPool() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);

        assertThat(hikari.getMaximumPoolSize()).isEqualTo(1);
    }
}

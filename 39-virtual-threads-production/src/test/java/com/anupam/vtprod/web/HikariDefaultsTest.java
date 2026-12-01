package com.anupam.vtprod.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Checks that application.yml applies the fail-fast pool configuration. */
@SpringBootTest
class HikariDefaultsTest {

    @Autowired
    private DataSource dataSource;

    @Test
    void appliesFailFastPoolSettings() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);

        assertThat(hikari.getMaximumPoolSize()).isEqualTo(20);
        assertThat(hikari.getMinimumIdle()).isEqualTo(20);
        assertThat(hikari.getConnectionTimeout()).isEqualTo(3000);
        assertThat(hikari.getLeakDetectionThreshold()).isEqualTo(30000);
    }
}

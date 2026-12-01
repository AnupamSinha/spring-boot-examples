package com.anupam.jpavsjooq;

import com.anupam.jpavsjooq.domain.OrderService;
import com.anupam.jpavsjooq.seed.SampleDataLoader;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Base class: one shared application context (H2, no Docker) and the deterministic dataset
 * reloaded before every test.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractIntegrationTest {

    @Autowired
    protected SampleDataLoader sampleData;

    @Autowired
    protected List<OrderService> services;

    @Autowired
    protected EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void reloadSampleData() {
        sampleData.reload();
    }

    protected OrderService service(String name) {
        return services.stream()
                .filter(s -> s.implementationName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    /** Hibernate statistics with a clean slate. */
    protected Statistics freshStatistics() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        return statistics;
    }
}

package com.anupam.duckdb.cache;

import java.time.LocalDateTime;

import com.anupam.duckdb.data.SampleDataService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Fills the OLTP database with a small deterministic set of orders at startup and loads the
 * analytics cache once, so the cache endpoints work right away. Uses the same formulas as the
 * sample files (see {@link SampleDataService}) for order numbers 1..{@value #ORDERS}.
 */
@Component
public class OltpSeeder implements ApplicationRunner {

    /** Number of seeded OLTP orders. */
    public static final int ORDERS = 500;

    private final OltpOrderRepository oltp;
    private final AnalyticsCacheService cache;

    /**
     * Creates the seeder.
     *
     * @param oltp  the OLTP repository
     * @param cache the analytics cache
     */
    public OltpSeeder(OltpOrderRepository oltp, AnalyticsCacheService cache) {
        this.oltp = oltp;
        this.cache = cache;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed();
        cache.refresh();
    }

    /** Inserts the seed orders if the OLTP table is empty. */
    public void seed() {
        if (oltp.count() > 0) {
            return;
        }
        LocalDateTime start = LocalDateTime.of(2024, 1, 1, 0, 0);
        for (int i = 1; i <= ORDERS; i++) {
            oltp.insert(new OltpOrderRepository.NewOrder(
                    (i * 7L) % 50 + 1,
                    SampleDataService.COUNTRIES[i % 5],
                    SampleDataService.CATEGORIES[i % 4],
                    500 + (i * 37L) % 9500,
                    start.plusDays(i % 90)));
        }
    }
}

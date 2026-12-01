package com.anupam.duckdb.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodically refreshes the DuckDB analytics cache from the OLTP database. */
@Component
public class CacheRefreshJob {

    private static final Logger log = LoggerFactory.getLogger(CacheRefreshJob.class);

    private final AnalyticsCacheService cache;

    /**
     * Creates the job.
     *
     * @param cache the cache to refresh
     */
    public CacheRefreshJob(AnalyticsCacheService cache) {
        this.cache = cache;
    }

    /** Runs one refresh; failures are logged and retried at the next interval. */
    @Scheduled(fixedDelayString = "${duckdb.cache.refresh-interval:PT15M}",
            initialDelayString = "${duckdb.cache.refresh-interval:PT15M}")
    public void refresh() {
        try {
            cache.refresh();
        } catch (RuntimeException e) {
            log.warn("Scheduled cache refresh failed", e);
        }
    }
}

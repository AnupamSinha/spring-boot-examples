package com.anupam.replication.routing;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

/**
 * DataSource that hands out connections from SOURCE or TARGET. A thread pinned with {@link DatabaseContext}
 * (a write inside the write gate) always uses its pinned database; every other caller (reads) uses whichever
 * database is currently active. A connection already borrowed keeps talking to the database it was borrowed
 * from, so a switch only affects connections borrowed afterwards.
 */
public class RoutingDataSource extends AbstractRoutingDataSource {

    private final Supplier<Database> activeDatabase;

    /**
     * Creates the routing DataSource.
     *
     * @param source         DataSource of the source database
     * @param target         DataSource of the target database
     * @param activeDatabase supplies the database that unpinned callers should use
     */
    public RoutingDataSource(DataSource source, DataSource target, Supplier<Database> activeDatabase) {
        this.activeDatabase = activeDatabase;
        Map<Object, Object> targets = new HashMap<>();
        targets.put(Database.SOURCE, source);
        targets.put(Database.TARGET, target);
        setTargetDataSources(targets);
        setLenientFallback(false);
        afterPropertiesSet();
    }

    @Override
    protected Object determineCurrentLookupKey() {
        return DatabaseContext.pinned().orElseGet(activeDatabase);
    }
}

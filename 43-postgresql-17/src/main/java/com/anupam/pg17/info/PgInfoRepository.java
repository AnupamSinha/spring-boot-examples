package com.anupam.pg17.info;

import java.util.List;

/**
 * Read-only access to PostgreSQL 17 system views and UUID functions.
 */
public interface PgInfoRepository {

    /**
     * Inspects a UUID with {@code uuid_extract_version} and {@code uuid_extract_timestamp}.
     *
     * @param uuid canonical UUID text
     * @return version and timestamp
     */
    UuidInfo inspectUuid(String uuid);

    /**
     * Reads {@code pg_stat_checkpointer}.
     *
     * @return the single statistics row
     */
    CheckpointerStats checkpointer();

    /**
     * Reads {@code pg_wait_events}.
     *
     * @param name exact wait event name, or null for all (limited)
     * @return matching rows
     */
    List<WaitEvent> waitEvents(String name);
}

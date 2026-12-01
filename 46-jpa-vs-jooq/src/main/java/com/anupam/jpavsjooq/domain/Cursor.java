package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;

/**
 * Keyset pagination position: the sort key of the last row already seen. The id is the unique
 * tiebreaker, so rows with identical timestamps are neither skipped nor repeated.
 *
 * @param createdAt creation time of the last row seen
 * @param id        id of the last row seen
 * @author Anupam
 */
public record Cursor(OffsetDateTime createdAt, long id) {

    /** Normalises {@code createdAt} to UTC. */
    public Cursor {
        createdAt = Times.utc(createdAt);
    }
}

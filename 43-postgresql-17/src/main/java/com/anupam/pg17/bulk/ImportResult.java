package com.anupam.pg17.bulk;

import java.util.List;

/**
 * Outcome of a bulk load.
 *
 * @param rowsLoaded rows inserted, as reported by COPY
 * @param notices    NOTICE messages the server sent during the COPY (skipped-row messages), if the
 *                   driver surfaced them
 */
public record ImportResult(long rowsLoaded, List<String> notices) {
}

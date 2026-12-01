package com.anupam.jpavsjooq.web;

/**
 * Request body for changing an order's status.
 *
 * @param status  the new status
 * @param version the version the client last read
 * @author Anupam
 */
public record StatusUpdateRequest(String status, long version) {
}

package com.anupam.replication.cutover;

/**
 * Response body of the switch operation.
 *
 * @param outcome SWITCHED, REFUSED or INVALID
 * @param message explanation
 * @param status  status after the attempt
 */
public record CutoverResult(String outcome, String message, CutoverStatus status) {
}

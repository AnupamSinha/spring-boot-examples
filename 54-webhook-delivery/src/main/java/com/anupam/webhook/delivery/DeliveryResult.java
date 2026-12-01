package com.anupam.webhook.delivery;

/**
 * Result of one delivery attempt. Any HTTP status is a normal result. Status 0 means no HTTP response.
 *
 * @param statusCode        HTTP status, or 0 for timeout, refused connection, DNS error or blocked target
 * @param retryAfterSeconds value of a numeric Retry-After header, or null
 * @param error             error text when no response was received
 * @param responseSnippet   first 1 KB of the response body
 * @param durationMs        elapsed time
 * @param permanentFailure  true when retrying cannot help (blocked or invalid target URL)
 */
public record DeliveryResult(int statusCode, Long retryAfterSeconds, String error,
                             String responseSnippet, long durationMs, boolean permanentFailure) {

    /** A transient failure without an HTTP response. */
    public static DeliveryResult failure(String error) {
        return new DeliveryResult(0, null, error, null, 0, false);
    }

    /** A failure that retrying cannot fix, such as a blocked address. */
    public static DeliveryResult permanent(String error, long durationMs) {
        return new DeliveryResult(0, null, error, null, durationMs, true);
    }
}

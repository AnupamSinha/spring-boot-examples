package com.anupam.webhook.delivery;

/** Pure status-code classification: deliver, retry, or dead-letter. */
public final class ResponseClassifier {

    private ResponseClassifier() {
    }

    /** True for 2xx. */
    public static boolean isSuccess(int status) {
        return status >= 200 && status < 300;
    }

    /** True for statuses that may succeed later: no response (0), 408, 429 and 5xx. */
    public static boolean isRetryable(int status) {
        return status == 0 || status == 408 || status == 429 || status >= 500;
    }

    /**
     * Classifies a result. 2xx delivers. Retryable statuses retry until attempts run out.
     * Other 4xx (including 410), 3xx and permanent failures go to the dead letter state.
     */
    public static Outcome classify(DeliveryResult result, int attempt, int maxAttempts) {
        if (result.permanentFailure()) {
            return Outcome.DEAD_LETTER;
        }
        return classify(result.statusCode(), attempt, maxAttempts);
    }

    /** Classifies a bare status code. */
    public static Outcome classify(int status, int attempt, int maxAttempts) {
        if (isSuccess(status)) {
            return Outcome.DELIVERED;
        }
        if (!isRetryable(status)) {
            return Outcome.DEAD_LETTER;
        }
        return attempt >= maxAttempts ? Outcome.DEAD_LETTER : Outcome.RETRY;
    }
}

package com.anupam.globalratelimiter.core;

/**
 * Redis key naming. The text in braces is the hash tag (for example a hashed API key).
 * Every key of one tag lands in the same Redis Cluster slot, whatever the policy.
 * Format: {@code rl:{tag}:policy:kind}.
 *
 * @author Anupam
 */
public final class KeyNames {

    private KeyNames() {
    }

    /**
     * Key of the central token bucket.
     *
     * @param tag    hash tag, without braces
     * @param policy policy name, without braces
     * @return the key
     */
    public static String bucket(String tag, String policy) {
        return build(tag, policy, "bucket");
    }

    /**
     * Key of the local lease balance.
     *
     * @param tag    hash tag, without braces
     * @param policy policy name, without braces
     * @return the key
     */
    public static String lease(String tag, String policy) {
        return build(tag, policy, "lease");
    }

    /**
     * Key of the renewal lock.
     *
     * @param tag    hash tag, without braces
     * @param policy policy name, without braces
     * @return the key
     */
    public static String renewing(String tag, String policy) {
        return build(tag, policy, "renewing");
    }

    private static String build(String tag, String policy, String kind) {
        requireNoBraces(tag, "tag");
        requireNoBraces(policy, "policy");
        return "rl:{" + tag + "}:" + policy + ":" + kind;
    }

    private static void requireNoBraces(String value, String what) {
        if (value == null || value.isEmpty() || value.contains("{") || value.contains("}")) {
            throw new IllegalArgumentException("Invalid " + what + ": " + value);
        }
    }
}

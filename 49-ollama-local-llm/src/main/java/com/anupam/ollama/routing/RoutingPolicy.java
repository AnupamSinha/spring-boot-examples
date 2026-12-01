package com.anupam.ollama.routing;

import java.util.regex.Pattern;

/**
 * Decides where a request goes. The rules are applied in this order:
 * <ol>
 *   <li>Sensitive requests stay on the local model. There is no cloud fallback: if the local model fails, the
 *       request fails.</li>
 *   <li>If the cloud backend is not available, everything goes local, with no fallback.</li>
 *   <li>Requests whose complexity score is at or above the threshold go to the cloud first, with the local model
 *       as fallback.</li>
 *   <li>All other requests go local first. If cloud fallback is enabled, the cloud is the fallback.</li>
 * </ol>
 * The complexity score is a crude heuristic: one point per 100 characters, plus three if the message contains a
 * reasoning word. It is a placeholder, so log the decisions and review a sample.
 */
public final class RoutingPolicy {

    private static final Pattern REASONING_WORDS =
            Pattern.compile("\\b(explain|analyze|analyse|design|compare|why|how)\\b", Pattern.CASE_INSENSITIVE);

    private final int complexityThreshold;
    private final boolean cloudFallback;

    /**
     * Creates the policy.
     *
     * @param complexityThreshold score at or above which the cloud is preferred
     * @param cloudFallback       whether a failed local call may fall back to the cloud
     */
    public RoutingPolicy(int complexityThreshold, boolean cloudFallback) {
        this.complexityThreshold = complexityThreshold;
        this.cloudFallback = cloudFallback;
    }

    /**
     * Scores how demanding a message looks.
     *
     * @param message the user message
     * @return the complexity score
     */
    public int complexity(String message) {
        int score = message.length() / 100;
        if (REASONING_WORDS.matcher(message).find()) {
            score += 3;
        }
        return score;
    }

    /**
     * Chooses the route for a request.
     *
     * @param message        the user message
     * @param sensitive      true if the request contains data that must not leave the local machine
     * @param cloudAvailable true if the cloud backend is configured and enabled
     * @return the decision
     */
    public RoutingDecision decide(String message, boolean sensitive, boolean cloudAvailable) {
        int score = complexity(message);
        if (sensitive) {
            return new RoutingDecision(Route.LOCAL, null, "sensitive data stays local, no cloud fallback", score);
        }
        if (!cloudAvailable) {
            return new RoutingDecision(Route.LOCAL, null, "cloud backend is not enabled", score);
        }
        if (score >= complexityThreshold) {
            return new RoutingDecision(Route.CLOUD, Route.LOCAL,
                    "complexity " + score + " >= threshold " + complexityThreshold, score);
        }
        return new RoutingDecision(Route.LOCAL, cloudFallback ? Route.CLOUD : null,
                "complexity " + score + " < threshold " + complexityThreshold, score);
    }
}

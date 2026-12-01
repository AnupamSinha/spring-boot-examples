package com.anupam.ollama.routing;

/**
 * The outcome of the routing policy for one request.
 *
 * @param primary    the route tried first
 * @param fallback   the route tried if the primary fails or times out, or null if there is no fallback
 * @param reason     a short human-readable explanation, safe to log and return
 * @param complexity the complexity score that was computed for the request
 */
public record RoutingDecision(Route primary, Route fallback, String reason, int complexity) {
}

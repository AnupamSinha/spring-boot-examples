package com.anupam.ollama.routing;

/**
 * An answer together with how it was produced.
 *
 * @param reply      the answer text
 * @param backend    the name of the backend that answered
 * @param fellBack   true if the primary route failed and the fallback answered
 * @param reason     the routing reason
 * @param complexity the complexity score of the request
 */
public record RoutedResponse(String reply, String backend, boolean fellBack, String reason, int complexity) {
}

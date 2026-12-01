package com.anupam.ollama.health;

import java.util.List;

/**
 * The Ollama models this application needs, taken from configuration.
 *
 * @param names model names, each possibly with a tag
 */
public record RequiredModels(List<String> names) {
}

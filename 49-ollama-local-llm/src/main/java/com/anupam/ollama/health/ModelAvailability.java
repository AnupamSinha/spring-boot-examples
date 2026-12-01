package com.anupam.ollama.health;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure logic for deciding which required models are missing and for writing the error message.
 */
public final class ModelAvailability {

    private ModelAvailability() {
    }

    /**
     * Normalizes a model name the way Ollama resolves it: a name without a tag means {@code :latest}.
     *
     * @param name a model name such as {@code nomic-embed-text} or {@code llama3.1:8b}
     * @return the name with an explicit tag
     */
    public static String normalize(String name) {
        String trimmed = name.trim();
        return trimmed.contains(":") ? trimmed : trimmed + ":latest";
    }

    /**
     * Finds required models that are not installed.
     *
     * @param installed names reported by Ollama
     * @param required  names the application needs
     * @return missing models in the order given, without duplicates
     */
    public static List<String> missing(Collection<String> installed, Collection<String> required) {
        Set<String> have = new LinkedHashSet<>();
        installed.forEach(n -> have.add(normalize(n)));
        Set<String> missing = new LinkedHashSet<>();
        for (String name : required) {
            if (!have.contains(normalize(name))) {
                missing.add(name);
            }
        }
        return List.copyOf(missing);
    }

    /**
     * Builds the message shown when models are missing.
     *
     * @param baseUrl   the Ollama URL
     * @param missing   missing model names
     * @param installed installed model names
     * @return an actionable message
     */
    public static String missingMessage(String baseUrl, List<String> missing, Collection<String> installed) {
        StringBuilder sb = new StringBuilder("Ollama at ").append(baseUrl)
                .append(" is missing required model(s): ").append(String.join(", ", missing)).append(".\n");
        for (String m : missing) {
            sb.append("  Pull it with: ollama pull ").append(m).append('\n');
        }
        sb.append("  (with Docker Compose: docker compose exec ollama ollama pull <model>)\n");
        sb.append("  Installed models: ").append(installed.isEmpty() ? "none" : String.join(", ", installed));
        return sb.toString();
    }

    /**
     * Builds the message shown when Ollama cannot be reached.
     *
     * @param baseUrl the Ollama URL
     * @param cause   the failure text
     * @return an actionable message
     */
    public static String unreachableMessage(String baseUrl, String cause) {
        return "Cannot reach Ollama at " + baseUrl + " (" + cause + ").\n"
                + "  Start it with: ollama serve   (or: docker compose up -d)\n"
                + "  Check it with: curl " + baseUrl + "/api/tags";
    }
}

package com.anupam.ollama.chat;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.ai.ollama.api.OllamaOptions;

/**
 * Per-request generation settings. Null fields keep the configured defaults.
 *
 * @param temperature sampling temperature, 0.0 to 2.0
 * @param numPredict  maximum number of tokens to generate (Ollama option {@code num_predict})
 * @param keepAlive   how long Ollama keeps the model loaded after the request, for example {@code 10m}
 *                    (Ollama request field {@code keep_alive})
 */
public record GenerationOptions(
        @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,
        @Min(1) @Max(4096) Integer numPredict,
        @Pattern(regexp = "[0-9]{1,4}[smh]", message = "must look like 30s, 10m or 2h") String keepAlive) {

    /**
     * Returns options that change nothing.
     *
     * @return empty options
     */
    public static GenerationOptions none() {
        return new GenerationOptions(null, null, null);
    }

    /**
     * Converts these settings to Ollama options. The model and context size are never set here, so they come
     * from the configured defaults.
     *
     * @return Ollama options carrying only the fields that were set
     */
    public OllamaOptions toOllamaOptions() {
        OllamaOptions.Builder builder = OllamaOptions.builder();
        if (temperature != null) {
            builder.temperature(temperature);
        }
        if (numPredict != null) {
            builder.numPredict(numPredict);
        }
        if (keepAlive != null) {
            builder.keepAlive(keepAlive);
        }
        return builder.build();
    }
}

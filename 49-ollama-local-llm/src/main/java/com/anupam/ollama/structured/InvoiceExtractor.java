package com.anupam.ollama.structured;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.stereotype.Service;

/**
 * Extracts invoice fields with structured output. Small local models return malformed or implausible JSON
 * more often than hosted ones, so every result is validated and one retry is made.
 */
@Service
public class InvoiceExtractor {

    private static final Logger log = LoggerFactory.getLogger(InvoiceExtractor.class);
    private static final int MAX_ATTEMPTS = 2;

    private final ChatClient chatClient;

    /**
     * Creates the extractor.
     *
     * @param builder the auto-configured chat client builder
     */
    public InvoiceExtractor(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    /**
     * Extracts invoice fields from free text.
     *
     * @param text the invoice text
     * @return the data, or empty if the model did not produce a plausible result
     */
    public Optional<InvoiceData> extract(String text) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                InvoiceData data = chatClient.prompt()
                        .user("Extract the invoice fields from this text. totalCents is the total in minor "
                                + "units. currency is a three letter ISO code.\n\n" + text)
                        .options(OllamaOptions.builder().temperature(0.0).build())
                        .call()
                        .entity(InvoiceData.class);
                if (isPlausible(data)) {
                    return Optional.of(data);
                }
                log.debug("Attempt {}: implausible extraction result {}", attempt, data);
            } catch (RuntimeException e) {
                // Malformed JSON, a conversion failure or a model error. The raw output is only logged at debug
                // level because invoices can contain personal data.
                log.debug("Attempt {}: extraction failed", attempt, e);
            }
        }
        return Optional.empty();
    }

    static boolean isPlausible(InvoiceData d) {
        return d != null
                && d.vendor() != null && !d.vendor().isBlank()
                && d.invoiceNumber() != null && !d.invoiceNumber().isBlank()
                && d.totalCents() >= 0
                && d.currency() != null && d.currency().matches("[A-Z]{3}");
    }
}

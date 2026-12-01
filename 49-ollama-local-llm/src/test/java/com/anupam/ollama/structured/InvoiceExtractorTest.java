package com.anupam.ollama.structured;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.ollama.support.ScriptedChatModel;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

class InvoiceExtractorTest {

    private static final String GOOD = """
            {"vendor":"Acme Ltd","invoiceNumber":"INV-1042","totalCents":459900,"currency":"USD"}""";

    @Test
    void parsesAWellFormedAnswer() {
        ScriptedChatModel model = ScriptedChatModel.replying(GOOD);

        assertThat(new InvoiceExtractor(ChatClient.builder(model)).extract("invoice text"))
                .contains(new InvoiceData("Acme Ltd", "INV-1042", 459900, "USD"));
    }

    @Test
    void retriesOnceAfterMalformedJson() {
        AtomicInteger calls = new AtomicInteger();
        ScriptedChatModel model = new ScriptedChatModel(p -> calls.incrementAndGet() == 1
                ? "Sure! The invoice is from Acme." : GOOD);

        assertThat(new InvoiceExtractor(ChatClient.builder(model)).extract("invoice text")).isPresent();
        assertThat(calls).hasValue(2);
    }

    @Test
    void retriesOnceAfterAnImplausibleResult() {
        AtomicInteger calls = new AtomicInteger();
        String badCurrency = """
                {"vendor":"Acme Ltd","invoiceNumber":"INV-1042","totalCents":100,"currency":"dollars"}""";
        ScriptedChatModel model = new ScriptedChatModel(p -> calls.incrementAndGet() == 1 ? badCurrency : GOOD);

        assertThat(new InvoiceExtractor(ChatClient.builder(model)).extract("invoice text")).isPresent();
    }

    @Test
    void givesUpAfterTwoFailures() {
        ScriptedChatModel model = ScriptedChatModel.replying("not json at all");

        assertThat(new InvoiceExtractor(ChatClient.builder(model)).extract("invoice text")).isEmpty();
        assertThat(model.prompts()).hasSize(2);
    }

    @Test
    void plausibilityRejectsNegativeTotalsAndBlankFields() {
        assertThat(InvoiceExtractor.isPlausible(new InvoiceData("A", "1", -1, "USD"))).isFalse();
        assertThat(InvoiceExtractor.isPlausible(new InvoiceData(" ", "1", 1, "USD"))).isFalse();
        assertThat(InvoiceExtractor.isPlausible(new InvoiceData("A", "", 1, "USD"))).isFalse();
        assertThat(InvoiceExtractor.isPlausible(null)).isFalse();
    }
}

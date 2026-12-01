package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;

import com.anupam.springai10.dto.TicketSummary;
import com.anupam.springai10.service.SupportBot;
import com.anupam.springai10.support.ScriptedChatModel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.ParameterizedTypeReference;

/**
 * Structured output through {@code .entity(...)}: mapping, format instructions and failure handling.
 */
class StructuredOutputTest {

    private static final String TICKET_JSON = """
            {"category":"SHIPPING","urgency":"HIGH","summary":"Parcel is late.",
             "suggestedActions":["Check tracking","Email the customer"]}""";

    private ScriptedChatModel model;
    private ChatClient client;

    @BeforeEach
    void setUp() {
        model = new ScriptedChatModel();
        client = ChatClient.create(model);
    }

    @Test
    void jsonReplyIsMappedToTheRecord() {
        model.reply(TICKET_JSON);

        TicketSummary summary = client.prompt().user("My parcel is late").call().entity(TicketSummary.class);

        assertThat(summary).isEqualTo(new TicketSummary(
                "SHIPPING", "HIGH", "Parcel is late.", List.of("Check tracking", "Email the customer")));
    }

    @Test
    void formatInstructionsDerivedFromTheTypeAreAddedToThePrompt() {
        model.reply(TICKET_JSON);

        client.prompt().user("My parcel is late").call().entity(TicketSummary.class);

        String userText = ScriptedChatModel.userText(model.lastPrompt());
        assertThat(userText).contains("My parcel is late");
        assertThat(userText).contains("JSON").contains("suggestedActions").contains("urgency");
    }

    @Test
    void markdownFencedJsonIsStillParsed() {
        model.reply("```json\n" + TICKET_JSON + "\n```");

        TicketSummary summary = client.prompt().user("x").call().entity(TicketSummary.class);

        assertThat(summary.category()).isEqualTo("SHIPPING");
    }

    @Test
    void genericListsUseParameterizedTypeReference() {
        model.reply("[" + TICKET_JSON + "," + TICKET_JSON + "]");

        List<TicketSummary> summaries = client.prompt().user("two tickets").call()
                .entity(new ParameterizedTypeReference<List<TicketSummary>>() { });

        assertThat(summaries).hasSize(2);
    }

    @Test
    void unparsableReplyThrows() {
        model.reply("Sorry, I cannot help with that.");

        assertThatThrownBy(() -> client.prompt().user("x").call().entity(TicketSummary.class))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void botRetriesParseFailureOnceThenGivesUp() {
        model.reply("not json").reply("still not json");
        SupportBot bot = new SupportBot(client, client, client);

        Optional<TicketSummary> result = bot.summarize("my parcel is late");

        assertThat(result).isEmpty();
        assertThat(model.prompts()).hasSize(2);
    }

    @Test
    void botReturnsTheSecondAttemptWhenTheRetrySucceeds() {
        model.reply("not json").reply(TICKET_JSON);
        SupportBot bot = new SupportBot(client, client, client);

        assertThat(bot.summarize("my parcel is late")).isPresent();
        assertThat(model.prompts()).hasSize(2);
    }

    @Test
    void transportErrorsAreNotRetriedOrSwallowed() {
        model.failWith(new IllegalStateException("401 from provider")).reply(TICKET_JSON);
        SupportBot bot = new SupportBot(client, client, client);

        assertThatThrownBy(() -> bot.summarize("x"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("401");
        assertThat(model.prompts()).hasSize(1);
    }
}

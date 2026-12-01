package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.anupam.springai10.support.ScriptedChatModel;
import com.anupam.springai10.support.WithFakeModels;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * HTTP API of the support bot with the scripted model. No network is used.
 */
@WithFakeModels
@AutoConfigureMockMvc
class SupportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScriptedChatModel model;

    @BeforeEach
    void resetScript() {
        model.reset();
    }

    private static String json(String body) {
        return body;
    }

    @Test
    void chatCreatesAConversationIdAndAnswers() throws Exception {
        model.reply("Hello from the fake model");

        mockMvc.perform(post("/api/support/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"message\":\"hi\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Hello from the fake model"))
                .andExpect(jsonPath("$.conversationId").isNotEmpty());
    }

    @Test
    void chatRemembersTheConversationAndUsesTheOrderTool() throws Exception {
        model.callTool("lookupOrder", "{\"orderId\":\"ORD-1042\"}")
                .replyWith(prompt -> "Your order is " + toolStatus(prompt))
                .replyWith(prompt -> "history seen: " + ScriptedChatModel.userText(prompt).contains("Where is ORD-1042?"));

        mockMvc.perform(post("/api/support/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"conversationId\":\"it-conv-1\",\"message\":\"Where is ORD-1042?\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(containsString("SHIPPED")));

        mockMvc.perform(post("/api/support/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"conversationId\":\"it-conv-1\",\"message\":\"and now?\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("history seen: true"));
    }

    @Test
    void differentConversationIdsDoNotShareHistory() throws Exception {
        model.reply("one").replyWith(prompt ->
                "saw first message: " + ScriptedChatModel.userText(prompt).contains("secret of A"));

        mockMvc.perform(post("/api/support/chat").contentType(MediaType.APPLICATION_JSON)
                .content(json("{\"conversationId\":\"it-A\",\"message\":\"secret of A\"}")));
        mockMvc.perform(post("/api/support/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"conversationId\":\"it-B\",\"message\":\"hello\"}")))
                .andExpect(jsonPath("$.answer").value("saw first message: false"));
    }

    @Test
    void blankMessageIsRejected() throws Exception {
        mockMvc.perform(post("/api/support/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"message\":\"  \"}")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidConversationIdIsRejected() throws Exception {
        mockMvc.perform(post("/api/support/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"conversationId\":\"../etc/passwd\",\"message\":\"hi\"}")))
                .andExpect(status().isBadRequest());
        assertThat(model.prompts()).isEmpty();
    }

    @Test
    void summarizeReturnsStructuredOutput() throws Exception {
        model.reply("{\"category\":\"REFUND\",\"urgency\":\"LOW\",\"summary\":\"Wants money back.\","
                + "\"suggestedActions\":[\"Send refund form\"]}");

        mockMvc.perform(post("/api/support/summarize").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"text\":\"I want a refund\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("REFUND"))
                .andExpect(jsonPath("$.suggestedActions[0]").value("Send refund form"));
    }

    @Test
    void summarizeReturnsBadGatewayWhenTheModelReplyCannotBeParsed() throws Exception {
        model.reply("no json").reply("still no json");

        mockMvc.perform(post("/api/support/summarize").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"text\":\"I want a refund\"}")))
                .andExpect(status().isBadGateway());
    }

    @Test
    void policyEndpointInjectsRetrievedPolicyText() throws Exception {
        mockMvc.perform(post("/api/support/policy/reload")).andExpect(status().isOk())
                .andExpect(jsonPath("$.chunks").isNumber());
        model.replyWith(prompt -> ScriptedChatModel.userText(prompt));

        mockMvc.perform(post("/api/support/policy").contentType(MediaType.APPLICATION_JSON)
                        .content(json("{\"text\":\"refund within 30 days of delivery unused items\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(containsString("30 days")));
    }

    @Test
    void modelEndpointReportsTheDefaultChatOptions() throws Exception {
        mockMvc.perform(get("/api/support/model"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("fake-model"))
                .andExpect(jsonPath("$.temperature").value(0.0));
    }

    private static String toolStatus(org.springframework.ai.chat.prompt.Prompt prompt) {
        var messages = prompt.getInstructions();
        var last = (org.springframework.ai.chat.messages.ToolResponseMessage) messages.get(messages.size() - 1);
        return last.getResponses().get(0).responseData();
    }
}

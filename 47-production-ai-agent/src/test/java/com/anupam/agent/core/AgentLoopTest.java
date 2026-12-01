package com.anupam.agent.core;

import static com.anupam.agent.support.ScriptedChatModel.text;
import static com.anupam.agent.support.ScriptedChatModel.toolCall;
import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.agent.support.AgentIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

/** Loop behavior of the orchestrator against a scripted model. No network, no API key. */
class AgentLoopTest extends AgentIntegrationTest {

    private List<Map<String, Object>> audit() {
        return jdbc.queryForList("SELECT tool_name, arguments, result_summary, outcome, duration_ms "
                + "FROM agent_tool_audit ORDER BY id");
    }

    private static String lastToolResponse(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        ToolResponseMessage last = (ToolResponseMessage) messages.get(messages.size() - 1);
        return last.getResponses().get(0).responseData();
    }

    @Test
    void normalToolCallLoop() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}"))
                .then(text("Order 48213 has shipped."));

        AgentResponse response = chat("alice", "Where is order 48213?");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(response.message()).isEqualTo("Order 48213 has shipped.");
        assertThat(response.iterations()).isEqualTo(2);
        assertThat(model.calls()).isEqualTo(2);
        assertThat(response.totalTokens()).isEqualTo(240);
        assertThat(response.costUsd()).isGreaterThan(0.0);

        Prompt first = model.prompts().get(0);
        assertThat(first.getInstructions().get(0)).isInstanceOf(SystemMessage.class);
        ToolCallingChatOptions options = (ToolCallingChatOptions) first.getOptions();
        assertThat(options.getInternalToolExecutionEnabled()).isFalse();
        assertThat(options.getToolCallbacks()).extracting(ToolCallback::getToolDefinition)
                .extracting(d -> d.name()).contains("lookupOrder", "cancelOrder");

        String toolData = lastToolResponse(model.prompts().get(1));
        assertThat(toolData).startsWith("<tool_result>").endsWith("</tool_result>").contains("SHIPPED");

        assertThat(audit()).hasSize(1);
        assertThat(audit().get(0)).containsEntry("TOOL_NAME", "lookupOrder").containsEntry("OUTCOME", "SUCCESS");
    }

    @Test
    void stopsAtMaxIterations() {
        for (int i = 1; i <= 5; i++) {
            model.then(toolCall("c" + i, "lookupOrder", "{\"orderId\":\"" + i + "\"}"));
        }

        AgentResponse response = chat("alice", "Look at every order please");

        assertThat(response.status()).isEqualTo(AgentStatus.MAX_ITERATIONS);
        assertThat(model.calls()).isEqualTo(5);
        assertThat(response.iterations()).isEqualTo(5);
        assertThat(audit()).hasSize(5);
    }

    @Test
    void stopsWhenTheModelRepeatsTheSameCall() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}"))
                .then(toolCall("c2", "lookupOrder", "{ \"orderId\" : \"48213\" }"))   // same call, different spacing
                .then(toolCall("c3", "lookupOrder", "{\"orderId\":\"48213\"}"))
                .then(toolCall("c4", "lookupOrder", "{\"orderId\":\"48213\"}"));

        AgentResponse response = chat("alice", "Where is order 48213?");

        assertThat(response.status()).isEqualTo(AgentStatus.LOOP_DETECTED);
        assertThat(model.calls()).isEqualTo(4);
        assertThat(audit()).extracting(r -> r.get("OUTCOME"))
                .containsExactly("SUCCESS", "SUCCESS", "LOOP_BLOCKED", "LOOP_BLOCKED");
    }

    @Test
    void interventionLetsTheModelRecover() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}"))
                .then(toolCall("c2", "lookupOrder", "{\"orderId\":\"48213\"}"))
                .then(toolCall("c3", "lookupOrder", "{\"orderId\":\"48213\"}"))
                .then(text("It shipped."));

        AgentResponse response = chat("alice", "Where is order 48213?");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(lastToolResponse(model.prompts().get(3))).contains("already called this tool");
    }

    @Test
    void stopsWhenTheCostBudgetIsExceededAndRunsNoTool() {
        // 300,000 prompt tokens at $2.50 per million is $0.75, over the $0.50 limit.
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}", 300_000, 100));

        AgentResponse response = chat("alice", "Where is order 48213?");

        assertThat(response.status()).isEqualTo(AgentStatus.COST_LIMITED);
        assertThat(response.costUsd()).isGreaterThan(0.5);
        assertThat(model.calls()).isEqualTo(1);
        assertThat(audit()).isEmpty();
    }

    @Test
    void stopsWhenTheTokenBudgetIsExceeded() {
        // $0.15, under the cost limit, but 60,000 tokens is over the 50,000 token limit.
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}", 60_000, 0));

        AgentResponse response = chat("alice", "Where is order 48213?");

        assertThat(response.status()).isEqualTo(AgentStatus.COST_LIMITED);
        assertThat(audit()).isEmpty();
    }

    @Test
    void budgetAccumulatesAcrossIterationsOfOneRequest() {
        // Two calls of 30,000 tokens each. The first tool runs, the second call crosses the 50,000 token limit.
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}", 30_000, 0))
                .then(toolCall("c2", "lookupOrder", "{\"orderId\":\"48214\"}", 30_000, 0));

        AgentResponse response = chat("alice", "Check my orders");

        assertThat(response.status()).isEqualTo(AgentStatus.COST_LIMITED);
        assertThat(model.calls()).isEqualTo(2);
        assertThat(audit()).hasSize(1);
    }

    @Test
    void budgetIsPerRequestNotPerConversation() {
        String conversation = conversations.create("alice");
        model.then(text("one", 150_000, 0)).then(text("two", 150_000, 0));

        // Each request spends $0.375. Together they exceed $0.50, but each is under it.
        assertThat(chat("alice", conversation, "first").status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(chat("alice", conversation, "second").status()).isEqualTo(AgentStatus.SUCCESS);
    }

    @Test
    void invalidArgumentsAreRejectedAndFedBackToTheModel() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"1; DROP TABLE orders\"}"))
                .then(toolCall("c2", "lookupOrder", "not json"))
                .then(toolCall("c3", "lookupOrder", "{}"))
                .then(text("Sorry, I could not look that up."));

        AgentResponse response = chat("alice", "Look up order 1; DROP TABLE orders");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(audit()).extracting(r -> r.get("OUTCOME")).containsOnly("VALIDATION_REJECTED");
        assertThat(lastToolResponse(model.prompts().get(1))).contains("Invalid arguments", "must be a number");
        assertThat(lastToolResponse(model.prompts().get(2))).contains("not valid JSON");
        assertThat(lastToolResponse(model.prompts().get(3))).contains("orderId is required");
    }

    @Test
    void unknownToolIsAnErrorTheModelCanReadNotACrash() {
        model.then(toolCall("c1", "dropAllTables", "{}"))
                .then(text("I cannot do that."));

        AgentResponse response = chat("alice", "Please drop all tables");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(lastToolResponse(model.prompts().get(1))).contains("Unknown tool", "lookupOrder");
        assertThat(audit().get(0)).containsEntry("OUTCOME", "UNKNOWN_TOOL");
    }

    @Test
    void aSlowToolTimesOutAndTheModelSeesTheFailure() {
        model.then(toolCall("c1", "slowReport", "{}"))
                .then(text("The report is not available right now."));

        long start = System.nanoTime();
        AgentResponse response = chat("alice", "Run the report");
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(elapsedMs).isLessThan(4_000);   // the tool sleeps 5 s, the timeout is 300 ms
        assertThat(audit().get(0)).containsEntry("OUTCOME", "TIMEOUT");
        assertThat(lastToolResponse(model.prompts().get(1))).contains("timed out");
    }

    @Test
    void toolsCannotReadAnotherUsersOrder() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}"))   // alice's order
                .then(text("I could not find that order."));

        AgentResponse response = chat("bob", "Where is order 48213?");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(lastToolResponse(model.prompts().get(1))).contains("Order not found").doesNotContain("SHIPPED");
        assertThat(audit().get(0)).containsEntry("OUTCOME", "FAILURE");
    }

    @Test
    void auditRowsHoldToolArgumentsResultAndDuration() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48214\"}")).then(text("Paid."));

        chat("alice", "Status of 48214?");

        Map<String, Object> row = audit().get(0);
        assertThat(row.get("ARGUMENTS").toString()).contains("48214");
        assertThat(row.get("RESULT_SUMMARY").toString()).contains("PAID");
        assertThat(((Number) row.get("DURATION_MS")).longValue()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void auditRedactsSecretsInToolArguments() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"1\",\"password\":\"hunter2\"}"))
                .then(text("ok"));

        chat("alice", "hello");

        assertThat(audit().get(0).get("ARGUMENTS").toString()).doesNotContain("hunter2").contains("[REDACTED]");
    }
}

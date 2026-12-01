package com.anupam.agent.core;

import static com.anupam.agent.support.ScriptedChatModel.text;
import static com.anupam.agent.support.ScriptedChatModel.toolCall;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.agent.approval.ApprovalException;
import com.anupam.agent.support.AgentIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

/** The approval gate for state-changing tools. */
class ApprovalGateTest extends AgentIntegrationTest {

    private String orderStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id);
    }

    private List<String> outcomes() {
        return jdbc.queryForList("SELECT outcome FROM agent_tool_audit ORDER BY id", String.class);
    }

    @Test
    void aStateChangingToolDoesNotRunUntilApproved() {
        model.then(toolCall("c1", "cancelOrder", "{\"orderId\":\"48214\"}"));

        AgentResponse response = chat("alice", "Cancel order 48214");

        assertThat(response.status()).isEqualTo(AgentStatus.APPROVAL_REQUIRED);
        assertThat(response.pendingApproval().toolName()).isEqualTo("cancelOrder");
        assertThat(response.pendingApproval().arguments()).contains("48214");
        assertThat(orderStatus(48214)).isEqualTo("PAID");
        assertThat(outcomes()).containsExactly("APPROVAL_PENDING");
        assertThat(model.calls()).isEqualTo(1);
    }

    @Test
    void approvingRunsTheToolAndResumesTheTurnWithEarlierToolResults() {
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48214\"}"))
                .then(toolCall("c2", "cancelOrder", "{\"orderId\":\"48214\"}"));
        AgentResponse paused = chat("alice", "Cancel order 48214 if it has not shipped");
        assertThat(paused.status()).isEqualTo(AgentStatus.APPROVAL_REQUIRED);

        model.then(text("Order 48214 is cancelled."));
        AgentResponse resumed = orchestrator.resolveApproval("alice", paused.pendingApproval().actionId(), true);

        assertThat(resumed.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(resumed.message()).isEqualTo("Order 48214 is cancelled.");
        assertThat(orderStatus(48214)).isEqualTo("CANCELLED");
        assertThat(outcomes()).containsExactly("SUCCESS", "APPROVAL_PENDING", "SUCCESS");

        // The resumed prompt carries the original question, the earlier lookup and the approved call.
        List<Message> messages = model.prompts().get(2).getInstructions();
        assertThat(messages).hasAtLeastOneElementOfType(UserMessage.class);
        assertThat(messages.stream().filter(m -> m instanceof ToolResponseMessage).toList()).hasSize(2);
        assertThat(((AssistantMessage) messages.get(messages.size() - 2)).getToolCalls().get(0).name())
                .isEqualTo("cancelOrder");
        ToolResponseMessage last = (ToolResponseMessage) messages.get(messages.size() - 1);
        assertThat(last.getResponses().get(0).responseData()).contains("CANCELLED");
    }

    @Test
    void decliningTellsTheModelAndChangesNothing() {
        model.then(toolCall("c1", "cancelOrder", "{\"orderId\":\"48214\"}"));
        AgentResponse paused = chat("alice", "Cancel order 48214");

        model.then(text("Understood, I left the order as it is."));
        AgentResponse resumed = orchestrator.resolveApproval("alice", paused.pendingApproval().actionId(), false);

        assertThat(resumed.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(orderStatus(48214)).isEqualTo("PAID");
        assertThat(outcomes()).containsExactly("APPROVAL_PENDING", "DECLINED");
        List<Message> messages = model.prompts().get(1).getInstructions();
        ToolResponseMessage last = (ToolResponseMessage) messages.get(messages.size() - 1);
        assertThat(last.getResponses().get(0).responseData()).contains("declined");
    }

    @Test
    void anotherUserCannotResolveTheAction() {
        model.then(toolCall("c1", "cancelOrder", "{\"orderId\":\"48214\"}"));
        AgentResponse paused = chat("alice", "Cancel order 48214");

        assertThatThrownBy(() -> orchestrator.resolveApproval("bob", paused.pendingApproval().actionId(), true))
                .isInstanceOfSatisfying(ApprovalException.class,
                        e -> assertThat(e.reason()).isEqualTo(ApprovalException.Reason.NOT_FOUND));
        assertThat(orderStatus(48214)).isEqualTo("PAID");
    }

    @Test
    void anActionCanBeResolvedOnlyOnce() {
        model.then(toolCall("c1", "cancelOrder", "{\"orderId\":\"48214\"}")).then(text("Done."));
        AgentResponse paused = chat("alice", "Cancel order 48214");
        orchestrator.resolveApproval("alice", paused.pendingApproval().actionId(), true);

        assertThatThrownBy(() -> orchestrator.resolveApproval("alice", paused.pendingApproval().actionId(), true))
                .isInstanceOfSatisfying(ApprovalException.class,
                        e -> assertThat(e.reason()).isEqualTo(ApprovalException.Reason.CONFLICT));
    }

    @Test
    void anExpiredActionCannotBeApproved() {
        model.then(toolCall("c1", "cancelOrder", "{\"orderId\":\"48214\"}"));
        AgentResponse paused = chat("alice", "Cancel order 48214");
        jdbc.update("UPDATE agent_pending_action SET expires_at = TIMESTAMP '2000-01-01 00:00:00'");

        assertThatThrownBy(() -> orchestrator.resolveApproval("alice", paused.pendingApproval().actionId(), true))
                .isInstanceOfSatisfying(ApprovalException.class,
                        e -> assertThat(e.reason()).isEqualTo(ApprovalException.Reason.CONFLICT));
        assertThat(orderStatus(48214)).isEqualTo("PAID");
    }

    @Test
    void invalidArgumentsToAnApprovalToolAreRejectedWithoutBotheringTheUser() {
        model.then(toolCall("c1", "cancelOrder", "{\"orderId\":\"abc\"}")).then(text("I need a numeric order ID."));

        AgentResponse response = chat("alice", "Cancel my order");

        assertThat(response.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(outcomes()).containsExactly("VALIDATION_REJECTED");
    }

    @Test
    void approvalDoesNotBypassAuthorizationInsideTheTool() {
        // Bob's model asks to cancel Alice's order; Bob approves; the tool still refuses.
        model.then(toolCall("c1", "cancelOrder", "{\"orderId\":\"48214\"}"));
        AgentResponse paused = chat("bob", "Cancel order 48214");
        model.then(text("I could not cancel that order."));

        AgentResponse resumed = orchestrator.resolveApproval("bob", paused.pendingApproval().actionId(), true);

        assertThat(resumed.status()).isEqualTo(AgentStatus.SUCCESS);
        assertThat(orderStatus(48214)).isEqualTo("PAID");
        assertThat(outcomes()).containsExactly("APPROVAL_PENDING", "FAILURE");
        assertThat(Map.of("ok", true)).isNotEmpty();
    }
}

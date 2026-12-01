package com.anupam.agent.core;

import static com.anupam.agent.support.ScriptedChatModel.text;
import static com.anupam.agent.support.ScriptedChatModel.toolCall;
import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.agent.memory.ConversationMemory;
import com.anupam.agent.support.AgentIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;

/** Conversation memory on the JDBC repository (H2), through the orchestrator. */
class MemoryFlowTest extends AgentIntegrationTest {

    @Autowired
    private ConversationMemory memory;

    @Test
    void laterTurnsSeeEarlierTurns() {
        String conversation = conversations.create("alice");
        model.then(text("Hi Alice, how can I help?")).then(text("Order 48213 shipped."));

        chat("alice", conversation, "Hello, my order is 48213");
        chat("alice", conversation, "Has it shipped?");

        List<Message> secondPrompt = model.prompts().get(1).getInstructions();
        assertThat(secondPrompt).extracting(Message::getText)
                .contains("Hello, my order is 48213", "Hi Alice, how can I help?", "Has it shipped?");
    }

    @Test
    void onlyTheVisibleTranscriptIsStoredNotToolMessages() {
        String conversation = conversations.create("alice");
        model.then(toolCall("c1", "lookupOrder", "{\"orderId\":\"48213\"}")).then(text("It shipped."));

        chat("alice", conversation, "Where is 48213?");

        List<Message> stored = memory.load(conversation);
        assertThat(stored).extracting(Message::getMessageType).containsExactly(MessageType.USER, MessageType.ASSISTANT);
        assertThat(stored.get(1).getText()).isEqualTo("It shipped.");
        assertThat(((AssistantMessage) stored.get(1)).hasToolCalls()).isFalse();
    }

    @Test
    void historyIsTrimmedToTheLimitOnAUserMessageBoundary() {
        String conversation = conversations.create("alice");    // limit is 6 messages in the test profile
        for (int i = 1; i <= 5; i++) {
            model.then(text("answer " + i));
            chat("alice", conversation, "question " + i);
        }

        List<Message> stored = memory.load(conversation);
        assertThat(stored).hasSizeLessThanOrEqualTo(6);
        assertThat(stored.get(0)).isInstanceOf(UserMessage.class);
        assertThat(stored.get(0).getText()).isEqualTo("question 3");
        assertThat(stored.get(stored.size() - 1).getText()).isEqualTo("answer 5");
    }

    @Test
    void memoryOfOneConversationIsInvisibleToAnother() {
        String first = conversations.create("alice");
        String second = conversations.create("alice");
        model.then(text("noted"));
        chat("alice", first, "secret plan");

        assertThat(memory.load(second)).isEmpty();
    }

    @Test
    void aConversationBelongsToItsOwnerOnly() {
        String aliceConversation = conversations.create("alice");

        assertThat(conversations.isOwnedBy(aliceConversation, "alice")).isTrue();
        assertThat(conversations.isOwnedBy(aliceConversation, "bob")).isFalse();
        assertThat(conversations.isOwnedBy("not-a-uuid", "alice")).isFalse();
    }
}

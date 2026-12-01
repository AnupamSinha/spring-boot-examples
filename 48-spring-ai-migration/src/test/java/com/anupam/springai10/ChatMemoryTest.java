package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.anupam.springai10.support.ScriptedChatModel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * Chat memory in 1.0 GA: {@code MessageWindowChatMemory} plus the memory advisor.
 */
class ChatMemoryTest {

    private ScriptedChatModel model;

    @BeforeEach
    void setUp() {
        model = new ScriptedChatModel();
    }

    private static ChatMemory window(int maxMessages) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(maxMessages)
                .build();
    }

    private static String ask(ChatClient client, String conversationId, String text) {
        return client.prompt()
                .user(text)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();
    }

    private static String allText(Prompt prompt) {
        StringBuilder sb = new StringBuilder();
        for (Message m : prompt.getInstructions()) {
            sb.append(m.getMessageType()).append(':').append(m.getText()).append('\n');
        }
        return sb.toString();
    }

    @Test
    void windowKeepsTheNewestMessages() {
        ChatMemory memory = window(4);
        for (int i = 1; i <= 6; i++) {
            memory.add("c1", new UserMessage("m" + i));
        }

        List<Message> kept = memory.get("c1");

        assertThat(kept).extracting(Message::getText).containsExactly("m3", "m4", "m5", "m6");
    }

    @Test
    void systemMessageSurvivesEviction() {
        ChatMemory memory = window(3);
        memory.add("c1", new SystemMessage("be brief"));
        for (int i = 1; i <= 5; i++) {
            memory.add("c1", new UserMessage("m" + i));
        }

        List<Message> kept = memory.get("c1");

        assertThat(kept).hasSize(3);
        assertThat(kept).extracting(Message::getText).contains("be brief");
        assertThat(kept).extracting(Message::getText).contains("m5").doesNotContain("m1", "m2");
    }

    @Test
    void evictionCountsMessagesNotWholeTurns() {
        ChatMemory memory = window(3);
        memory.add("c1", List.of(new UserMessage("u1"), new AssistantMessage("a1"),
                new UserMessage("u2"), new AssistantMessage("a2")));

        // On 1.0.0 the window cuts in the middle of a turn: the oldest user message is gone
        // while its answer stays.
        assertThat(memory.get("c1")).extracting(Message::getText).containsExactly("a1", "u2", "a2");
    }

    @Test
    void conversationsAreIsolatedFromEachOther() {
        ChatMemory memory = window(10);
        memory.add("alice", new UserMessage("alice secret"));
        memory.add("bob", new UserMessage("bob note"));

        assertThat(memory.get("alice")).extracting(Message::getText).containsExactly("alice secret");
        assertThat(memory.get("bob")).extracting(Message::getText).containsExactly("bob note");
        memory.clear("alice");
        assertThat(memory.get("alice")).isEmpty();
        assertThat(memory.get("bob")).hasSize(1);
    }

    @Test
    void advisorReplaysHistoryOfTheSameConversationOnly() {
        model.reply("ans-a1").reply("ans-b1").reply("ans-a2");
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(window(20)).build())
                .build();

        ask(client, "alice", "alice question one");
        ask(client, "bob", "bob question one");
        ask(client, "alice", "alice question two");

        String third = allText(model.prompts().get(2));
        assertThat(third).contains("alice question one").contains("ans-a1").contains("alice question two");
        assertThat(third).doesNotContain("bob question one").doesNotContain("ans-b1");
        String second = allText(model.prompts().get(1));
        assertThat(second).doesNotContain("alice question one");
    }

    @Test
    void advisorWindowEvictsOldTurns() {
        model.reply("ans-1").reply("ans-2").reply("ans-3").reply("ans-4");
        // Two messages per turn, so a window of 4 holds two full turns.
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(window(4)).build())
                .build();

        for (int i = 1; i <= 4; i++) {
            ask(client, "c1", "question-" + i);
        }

        String fourth = allText(model.prompts().get(3));
        assertThat(fourth).contains("question-2").contains("question-3").contains("question-4");
        assertThat(fourth).doesNotContain("question-1");
    }

    @Test
    void storedHistoryHoldsUserAndAssistantMessages() {
        model.reply("ans-1");
        ChatMemory memory = window(10);
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                .build();

        ask(client, "c1", "question-1");

        List<Message> stored = memory.get("c1");
        assertThat(stored).extracting(Message::getMessageType).containsExactly(MessageType.USER, MessageType.ASSISTANT);
        assertThat(stored.get(1)).isInstanceOf(AssistantMessage.class);
        assertThat(stored.get(1).getText()).isEqualTo("ans-1");
    }

    @Test
    void callWithoutConversationIdFallsBackToTheSharedDefaultConversation() {
        model.reply("ans-1").reply("ans-2");
        ChatMemory memory = window(10);
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).build())
                .build();

        // No exception is thrown. Every caller that omits the ID shares one history.
        client.prompt().user("first anonymous").call().content();
        client.prompt().user("second anonymous").call().content();

        assertThat(ChatMemory.DEFAULT_CONVERSATION_ID).isEqualTo("default");
        assertThat(memory.get(ChatMemory.DEFAULT_CONVERSATION_ID)).hasSize(4);
        assertThat(allText(model.prompts().get(1))).contains("first anonymous");
    }

    @Test
    void builderLevelConversationIdIsTheFallbackAndTheCallParameterOverridesIt() {
        model.reply("a").reply("b");
        ChatMemory memory = window(10);
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory).conversationId("fixed").build())
                .build();

        client.prompt().user("one").call().content();
        ask(client, "override", "two");

        assertThat(memory.get("fixed")).hasSize(2);
        assertThat(memory.get("override")).hasSize(2);
    }
}

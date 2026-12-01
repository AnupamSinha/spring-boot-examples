package com.anupam.agent.memory;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.agent.support.TestProps;
import com.anupam.agent.config.AgentProperties;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;

/** Trimming behaviour of {@link ConversationMemory} on Spring AI's in-memory repository. */
class ConversationMemoryTrimTest {

    private ConversationMemory memory(int max) {
        AgentProperties base = TestProps.defaults();
        AgentProperties props = new AgentProperties(base.maxIterations(), base.maxCostPerRequest(),
                base.maxTokensPerRequest(), base.maxInputLength(), base.maxToolOutputChars(),
                base.maxRepeatedToolCalls(), Duration.ofSeconds(1), base.pricing(),
                new AgentProperties.Memory(max), base.approval(), base.retry());
        var chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository()).maxMessages(max * 2).build();
        return new ConversationMemory(chatMemory, props);
    }

    @Test
    void keepsEverythingUnderTheLimit() {
        ConversationMemory memory = memory(6);
        memory.saveTurn("c", "q1", "a1");
        memory.saveTurn("c", "q2", "a2");

        assertThat(memory.load("c")).extracting(Message::getText).containsExactly("q1", "a1", "q2", "a2");
    }

    @Test
    void dropsOldestTurnsAndStartsOnAUserMessage() {
        ConversationMemory memory = memory(5);   // odd limit: a plain cut would start on an answer
        for (int i = 1; i <= 4; i++) {
            memory.saveTurn("c", "q" + i, "a" + i);
        }

        List<Message> kept = memory.load("c");
        assertThat(kept.get(0)).isInstanceOf(UserMessage.class);
        assertThat(kept).extracting(Message::getText).containsExactly("q3", "a3", "q4", "a4");
    }

    @Test
    void trimFunctionNeverReturnsALeadingAssistantMessage() {
        List<Message> all = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            all.add(new UserMessage("q" + i));
            all.add(new AssistantMessage("a" + i));
        }

        for (int max = 1; max <= 10; max++) {
            List<Message> trimmed = ConversationMemory.trim(all, max);
            assertThat(trimmed).hasSizeLessThanOrEqualTo(max);
            if (!trimmed.isEmpty()) {
                assertThat(trimmed.get(0)).isInstanceOf(UserMessage.class);
            }
        }
    }

    @Test
    void conversationsAreIsolated() {
        ConversationMemory memory = memory(6);
        memory.saveTurn("one", "q", "a");

        assertThat(memory.load("two")).isEmpty();
        memory.clear("one");
        assertThat(memory.load("one")).isEmpty();
    }
}

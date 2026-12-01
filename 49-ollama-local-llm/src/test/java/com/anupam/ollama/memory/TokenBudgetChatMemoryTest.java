package com.anupam.ollama.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

class TokenBudgetChatMemoryTest {

    private static final TokenEstimator ESTIMATOR = TokenEstimator.charsPerToken();

    private static String text(int tokens) {
        return "a".repeat(tokens * 4);   // exactly `tokens` tokens by the 4 chars rule
    }

    private static int total(List<Message> messages) {
        return messages.stream().mapToInt(ESTIMATOR::estimate).sum();
    }

    private TokenBudgetChatMemory memory(int budget) {
        return new TokenBudgetChatMemory(new InMemoryChatMemoryRepository(), ESTIMATOR, budget);
    }

    @Test
    void keepsEverythingThatFitsTheBudget() {
        TokenBudgetChatMemory memory = memory(100);

        memory.add("c1", List.of(new UserMessage(text(10)), new AssistantMessage(text(10))));

        assertThat(memory.get("c1")).hasSize(2);
    }

    @Test
    void dropsTheOldestMessagesFirstUntilUnderBudget() {
        TokenBudgetChatMemory memory = memory(60);
        memory.add("c1", List.of(new UserMessage("first-" + text(20)), new AssistantMessage(text(20))));
        memory.add("c1", List.of(new UserMessage("second-" + text(20)), new AssistantMessage(text(20))));

        List<Message> stored = memory.get("c1");

        assertThat(total(stored)).isLessThanOrEqualTo(60);
        assertThat(stored.get(stored.size() - 1).getMessageType()).isEqualTo(MessageType.ASSISTANT);
        assertThat(stored.stream().map(Message::getText)).noneMatch(t -> t.startsWith("first-"));
        assertThat(stored.stream().map(Message::getText)).anyMatch(t -> t.startsWith("second-"));
    }

    @Test
    void neverStartsHistoryWithAnAssistantMessage() {
        TokenBudgetChatMemory memory = memory(70);
        // 34 + 34 + 34 tokens with overhead: dropping the first user fits the budget (68) but would leave an
        // assistant message first, so that one is dropped as well
        memory.add("c1", List.of(new UserMessage(text(30)), new AssistantMessage(text(30)),
                new UserMessage(text(30))));

        List<Message> stored = memory.get("c1");

        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getMessageType()).isEqualTo(MessageType.USER);
    }

    @Test
    void alwaysKeepsSystemMessages() {
        TokenBudgetChatMemory memory = memory(50);
        memory.add("c1", List.of(new SystemMessage("be brief"), new UserMessage(text(30)),
                new AssistantMessage(text(30)), new UserMessage(text(10))));

        List<Message> stored = memory.get("c1");

        assertThat(stored.get(0).getMessageType()).isEqualTo(MessageType.SYSTEM);
        assertThat(stored.get(0).getText()).isEqualTo("be brief");
    }

    @Test
    void keepsTheNewestMessageEvenWhenItAloneExceedsTheBudget() {
        TokenBudgetChatMemory memory = memory(20);

        memory.add("c1", List.of(new UserMessage(text(500))));

        assertThat(memory.get("c1")).hasSize(1);
    }

    @Test
    void conversationsAreIndependentAndCanBeCleared() {
        TokenBudgetChatMemory memory = memory(100);
        memory.add("a", List.of(new UserMessage("one")));
        memory.add("b", List.of(new UserMessage("two")));

        memory.clear("a");

        assertThat(memory.get("a")).isEmpty();
        assertThat(memory.get("b")).hasSize(1);
    }

    @Test
    void rejectsANonPositiveBudget() {
        assertThatThrownBy(() -> memory(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void estimatorUsesAboutFourCharactersPerToken() {
        assertThat(ESTIMATOR.estimate("")).isZero();
        assertThat(ESTIMATOR.estimate("abcd")).isEqualTo(1);
        assertThat(ESTIMATOR.estimate("abcde")).isEqualTo(2);
        assertThat(ESTIMATOR.estimate((String) null)).isZero();
    }

    @Test
    void budgetCheckRequiresHistoryPlusAnswerToFitTheContext() {
        assertThat(MemoryConfig.fits(3000, 4096, 512)).isTrue();
        assertThat(MemoryConfig.fits(3600, 4096, 512)).isFalse();
        assertThat(MemoryConfig.fits(3584, 4096, 512)).isFalse();
    }
}

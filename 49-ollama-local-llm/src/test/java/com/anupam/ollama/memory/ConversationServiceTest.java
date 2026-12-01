package com.anupam.ollama.memory;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.ollama.support.ScriptedChatModel;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.prompt.Prompt;

class ConversationServiceTest {

    private static final TokenEstimator ESTIMATOR = TokenEstimator.charsPerToken();

    @Test
    void promptSentToTheModelStaysWithinTheHistoryBudget() {
        ScriptedChatModel model = ScriptedChatModel.replying("b".repeat(200));   // 50 tokens per reply
        TokenBudgetChatMemory memory = new TokenBudgetChatMemory(new InMemoryChatMemoryRepository(), ESTIMATOR, 200);
        ConversationService service = new ConversationService(ChatClient.builder(model), memory);

        for (int turn = 1; turn <= 8; turn++) {
            service.reply("c1", "turn-" + turn + " " + "q".repeat(100));
        }

        // History in each prompt = everything except the system prompt and the newest user message
        for (Prompt prompt : model.prompts()) {
            List<Message> instructions = prompt.getInstructions();
            int history = instructions.subList(1, instructions.size() - 1).stream()
                    .mapToInt(ESTIMATOR::estimate).sum();
            assertThat(history).isLessThanOrEqualTo(200);
        }
        // The last prompt does not contain the first turn any more, but does contain the previous one
        String last = model.lastPrompt().getContents();
        assertThat(last).doesNotContain("turn-1 ");
        assertThat(last).contains("turn-8 ");
        assertThat(last).contains("turn-7 ");
    }

    @Test
    void historyIsStoredPerConversationAndCanBeCleared() {
        ScriptedChatModel model = ScriptedChatModel.replying("ok");
        TokenBudgetChatMemory memory = new TokenBudgetChatMemory(new InMemoryChatMemoryRepository(), ESTIMATOR, 1000);
        ConversationService service = new ConversationService(ChatClient.builder(model), memory);

        service.reply("a", "hello a");
        service.reply("b", "hello b");

        assertThat(service.history("a")).extracting(ConversationService.StoredMessage::text)
                .containsExactly("hello a", "ok");
        assertThat(service.history("b")).hasSize(2);

        service.clear("a");

        assertThat(service.history("a")).isEmpty();
        assertThat(service.history("b")).hasSize(2);
    }
}

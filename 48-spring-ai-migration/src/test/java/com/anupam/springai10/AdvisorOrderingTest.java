package com.anupam.springai10;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.anupam.springai10.advisor.TimingLoggingAdvisor;
import com.anupam.springai10.support.ScriptedChatModel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;

/**
 * Advisors run lowest order first on the way in and unwind in reverse on the way out.
 */
class AdvisorOrderingTest {

    /** Records when it is entered, how long the prompt was, and when it unwinds. */
    private static final class Recorder implements CallAdvisor {
        private final String name;
        private final int order;
        private final List<String> events;
        private int promptMessagesSeen = -1;

        Recorder(String name, int order, List<String> events) {
            this.name = name;
            this.order = order;
            this.events = events;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public int getOrder() {
            return order;
        }

        @Override
        public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
            promptMessagesSeen = request.prompt().getInstructions().size();
            events.add("in:" + name);
            ChatClientResponse response = chain.nextCall(request);
            events.add("out:" + name);
            return response;
        }
    }

    private ScriptedChatModel model;
    private final List<String> events = new ArrayList<>();

    @BeforeEach
    void setUp() {
        model = new ScriptedChatModel();
    }

    @Test
    void lowestOrderRunsFirstAndUnwindsLast() {
        model.reply("ok");
        // Registered in a scrambled order on purpose.
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(
                        new Recorder("middle", 20, events),
                        new Recorder("first", 10, events),
                        new Recorder("last", 30, events))
                .build();

        client.prompt().user("hi").call().content();

        assertThat(events).containsExactly(
                "in:first", "in:middle", "in:last",
                "out:last", "out:middle", "out:first");
    }

    @Test
    void advisorsPassedPerRequestJoinTheDefaultsInOrder() {
        model.reply("ok");
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(new Recorder("default-20", 20, events))
                .build();

        client.prompt().user("hi").advisors(new Recorder("request-5", 5, events)).call().content();

        assertThat(events.subList(0, 2)).containsExactly("in:request-5", "in:default-20");
    }

    @Test
    void memoryAdvisorOrderIsTheDocumentedPrecedenceConstant() {
        ChatMemory memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository()).build();

        assertThat(MessageChatMemoryAdvisor.builder(memory).build().getOrder())
                .isEqualTo(Advisor.DEFAULT_CHAT_MEMORY_PRECEDENCE_ORDER);
        assertThat(MessageChatMemoryAdvisor.builder(memory).order(77).build().getOrder()).isEqualTo(77);
    }

    @Test
    void anAdvisorAfterMemorySeesHistoryAndOneBeforeMemoryDoesNot() {
        model.reply("ans-1").reply("ans-2");
        ChatMemory memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository()).build();
        Recorder beforeMemory = new Recorder("before-memory", Advisor.DEFAULT_CHAT_MEMORY_PRECEDENCE_ORDER - 1, events);
        TimingLoggingAdvisor afterMemory = new TimingLoggingAdvisor(0);
        Recorder afterMemoryRecorder = new Recorder("after-memory", 0, events);
        ChatClient client = ChatClient.builder(model)
                .defaultAdvisors(beforeMemory, afterMemory, afterMemoryRecorder,
                        MessageChatMemoryAdvisor.builder(memory).build())
                .build();

        for (String text : List.of("first", "second")) {
            client.prompt().user(text)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, "c1"))
                    .call().content();
        }

        // Second turn: user message only for the early advisor, history plus user message for the late one.
        assertThat(beforeMemory.promptMessagesSeen).isEqualTo(1);
        assertThat(afterMemoryRecorder.promptMessagesSeen).isEqualTo(3);
        assertThat(afterMemory.getCalls()).isEqualTo(2);
    }
}

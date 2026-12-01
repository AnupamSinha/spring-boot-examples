package com.anupam.agent.support;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * A fake {@link ChatModel} that plays back a script. Each entry is either a {@link ChatResponse}
 * to return or a {@link RuntimeException} to throw. No network, no API key.
 */
public class ScriptedChatModel implements ChatModel {

    private final Deque<Object> script = new ArrayDeque<>();
    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();

    /** Clears the script and the recorded prompts. */
    public synchronized void reset() {
        script.clear();
        prompts.clear();
    }

    /** Queues a response or an exception. */
    public synchronized ScriptedChatModel then(Object next) {
        script.add(next);
        return this;
    }

    /** Prompts received so far, in order. */
    public List<Prompt> prompts() {
        return new ArrayList<>(prompts);
    }

    /** Number of calls received. */
    public int calls() {
        return prompts.size();
    }

    @Override
    public synchronized ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        Object next = script.poll();
        if (next == null) {
            throw new IllegalStateException("ScriptedChatModel: script exhausted at call " + prompts.size());
        }
        if (next instanceof RuntimeException e) {
            throw e;
        }
        return (ChatResponse) next;
    }

    /** A final answer with default usage (100 prompt, 20 completion tokens). */
    public static ChatResponse text(String text) {
        return text(text, 100, 20);
    }

    /** A final answer with explicit usage. */
    public static ChatResponse text(String text, int promptTokens, int completionTokens) {
        return response(new AssistantMessage(text), promptTokens, completionTokens);
    }

    /** A turn that asks for one tool call, with default usage. */
    public static ChatResponse toolCall(String id, String name, String argumentsJson) {
        return toolCall(id, name, argumentsJson, 100, 20);
    }

    /** A turn that asks for one tool call, with explicit usage. */
    public static ChatResponse toolCall(String id, String name, String argumentsJson,
                                        int promptTokens, int completionTokens) {
        return response(new AssistantMessage("", Map.of(),
                List.of(new ToolCall(id, "function", name, argumentsJson))), promptTokens, completionTokens);
    }

    private static ChatResponse response(AssistantMessage message, int promptTokens, int completionTokens) {
        return new ChatResponse(List.of(new Generation(message)),
                ChatResponseMetadata.builder()
                        .usage(new DefaultUsage(promptTokens, completionTokens))
                        .build());
    }
}

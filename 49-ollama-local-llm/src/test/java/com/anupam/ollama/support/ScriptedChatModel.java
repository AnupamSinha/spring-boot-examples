package com.anupam.ollama.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

/**
 * A chat model for tests. It records every prompt and answers with whatever the responder returns. A responder
 * that throws simulates a failing model.
 */
public class ScriptedChatModel implements ChatModel {

    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();
    private volatile Function<Prompt, String> responder;

    public ScriptedChatModel(Function<Prompt, String> responder) {
        this.responder = responder;
    }

    public static ScriptedChatModel replying(String text) {
        return new ScriptedChatModel(p -> text);
    }

    public void respondWith(Function<Prompt, String> responder) {
        this.responder = responder;
    }

    public List<Prompt> prompts() {
        return prompts;
    }

    public Prompt lastPrompt() {
        return prompts.get(prompts.size() - 1);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        return response(responder.apply(prompt));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        prompts.add(prompt);
        String text = responder.apply(prompt);
        return Flux.fromArray(text.split("(?<= )")).map(ScriptedChatModel::response);
    }

    private static ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}

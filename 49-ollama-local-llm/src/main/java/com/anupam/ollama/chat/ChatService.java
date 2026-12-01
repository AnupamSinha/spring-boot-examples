package com.anupam.ollama.chat;

import com.anupam.ollama.error.LlmUnavailableException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

/**
 * Plain chat against the configured local model, with optional per-request options.
 */
@Service
public class ChatService {

    private final ChatClient chatClient;

    /**
     * Creates the service.
     *
     * @param builder the auto-configured chat client builder
     */
    public ChatService(ChatClient.Builder builder) {
        this.chatClient = builder
                .defaultSystem("You are a helpful assistant. Be concise.")
                .build();
    }

    /**
     * Asks the model and waits for the full answer.
     *
     * @param message the user message
     * @param options per-request options, may be {@link GenerationOptions#none()}
     * @return the model reply
     * @throws LlmUnavailableException if the model call fails
     */
    public String ask(String message, GenerationOptions options) {
        try {
            return chatClient.prompt()
                    .user(message)
                    .options(options.toOllamaOptions())
                    .call()
                    .content();
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("Local model call failed: " + e.getMessage(), e);
        }
    }

    /**
     * Asks the model and returns tokens as they arrive.
     *
     * @param message the user message
     * @param options per-request options
     * @return a stream of text fragments
     */
    public Flux<String> stream(String message, GenerationOptions options) {
        // defer: a failure while building the request becomes a stream error instead of a thrown exception
        return Flux.defer(() -> chatClient.prompt()
                .user(message)
                .options(options.toOllamaOptions())
                .stream()
                .content());
    }
}

package com.anupam.ollama.chat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * Chat and streaming endpoints.
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    /**
     * Creates the controller.
     *
     * @param chatService the chat service
     */
    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    /**
     * Request body for {@code POST /api/chat}.
     *
     * @param message     the user message
     * @param temperature optional sampling temperature
     * @param numPredict  optional token limit
     * @param keepAlive   optional model keep-alive, for example {@code 10m}
     */
    public record ChatRequest(
            @NotBlank @Size(max = 8000) String message,
            @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,
            @Min(1) @Max(4096) Integer numPredict,
            @Pattern(regexp = "[0-9]{1,4}[smh]", message = "must look like 30s, 10m or 2h") String keepAlive) {

        GenerationOptions options() {
            return new GenerationOptions(temperature, numPredict, keepAlive);
        }
    }

    /**
     * Response body for {@code POST /api/chat}.
     *
     * @param reply the model answer
     */
    public record ChatReply(String reply) {
    }

    /**
     * Answers a single message.
     *
     * @param request the message and optional generation settings
     * @return the model reply
     */
    @PostMapping
    public ChatReply chat(@Valid @RequestBody ChatRequest request) {
        return new ChatReply(chatService.ask(request.message(), request.options()));
    }

    /**
     * Streams the answer as server-sent events. Each token is a {@code token} event. The stream ends with a
     * {@code done} event, or an {@code error} event if the model fails midway.
     *
     * @param message     the user message
     * @param temperature optional sampling temperature
     * @param numPredict  optional token limit
     * @return an event stream
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(
            @RequestParam @NotBlank @Size(max = 8000) String message,
            @RequestParam(required = false) @DecimalMin("0.0") @DecimalMax("2.0") Double temperature,
            @RequestParam(required = false) @Min(1) @Max(4096) Integer numPredict) {
        GenerationOptions options = new GenerationOptions(temperature, numPredict, null);
        return chatService.stream(message, options)
                .map(token -> ServerSentEvent.builder(token).event("token").build())
                .concatWith(Flux.just(ServerSentEvent.<String>builder("").event("done").build()))
                .onErrorResume(e -> Flux.just(ServerSentEvent.<String>builder("model call failed")
                        .event("error").build()));
    }
}

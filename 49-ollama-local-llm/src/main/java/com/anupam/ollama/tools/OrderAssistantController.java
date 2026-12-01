package com.anupam.ollama.tools;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tool calling endpoint.
 */
@RestController
@RequestMapping("/api/tools")
public class OrderAssistantController {

    private final OrderAssistant assistant;

    /**
     * Creates the controller.
     *
     * @param assistant the assistant
     */
    public OrderAssistantController(OrderAssistant assistant) {
        this.assistant = assistant;
    }

    /**
     * Request body for the order assistant.
     *
     * @param question the question, for example "What is the status of order 10482?"
     */
    public record QuestionRequest(@NotBlank @Size(max = 2000) String question) {
    }

    /**
     * Response body for the order assistant.
     *
     * @param answer the model answer
     */
    public record AnswerResponse(String answer) {
    }

    /**
     * Answers an order question using tool calling.
     *
     * @param request the question
     * @return the answer
     */
    @PostMapping("/orders")
    public AnswerResponse orders(@Valid @RequestBody QuestionRequest request) {
        return new AnswerResponse(assistant.ask(request.question()));
    }
}

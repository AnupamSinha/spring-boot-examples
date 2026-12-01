package com.anupam.ollama.rag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Retrieval endpoints.
 */
@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final RagService ragService;

    /**
     * Creates the controller.
     *
     * @param ragService the RAG service
     */
    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    /**
     * Request body for indexing.
     *
     * @param content the document text
     * @param source  a label for the document
     */
    public record IndexRequest(@NotBlank @Size(max = 100_000) String content,
                               @NotBlank @Size(max = 200) String source) {
    }

    /**
     * Response body for indexing.
     *
     * @param chunks the number of chunks stored
     */
    public record IndexResponse(int chunks) {
    }

    /**
     * Request body for a question.
     *
     * @param question the question
     * @param source   optional source label to restrict retrieval to
     */
    public record AskRequest(@NotBlank @Size(max = 2000) String question, @Size(max = 200) String source) {
    }

    /**
     * Indexes a document.
     *
     * @param request the document
     * @return the number of chunks stored
     */
    @PostMapping("/documents")
    @ResponseStatus(HttpStatus.CREATED)
    public IndexResponse index(@Valid @RequestBody IndexRequest request) {
        return new IndexResponse(ragService.index(request.content(), request.source()));
    }

    /**
     * Answers a question from indexed documents.
     *
     * @param request the question
     * @return the answer with its sources
     */
    @PostMapping("/ask")
    public RagService.RagAnswer ask(@Valid @RequestBody AskRequest request) {
        return ragService.ask(request.question(), request.source());
    }
}

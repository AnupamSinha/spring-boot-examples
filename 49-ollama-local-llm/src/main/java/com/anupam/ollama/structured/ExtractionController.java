package com.anupam.ollama.structured;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Structured output endpoint.
 */
@RestController
@RequestMapping("/api/extract")
public class ExtractionController {

    private final InvoiceExtractor extractor;

    /**
     * Creates the controller.
     *
     * @param extractor the extractor
     */
    public ExtractionController(InvoiceExtractor extractor) {
        this.extractor = extractor;
    }

    /**
     * Request body for invoice extraction.
     *
     * @param text the invoice text
     */
    public record InvoiceRequest(@NotBlank @Size(max = 8000) String text) {
    }

    /**
     * Extracts invoice fields.
     *
     * @param request the invoice text
     * @return the extracted data, or 422 if the model produced nothing usable
     */
    @PostMapping("/invoice")
    public ResponseEntity<InvoiceData> invoice(@Valid @RequestBody InvoiceRequest request) {
        return extractor.extract(request.text())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).build());
    }
}

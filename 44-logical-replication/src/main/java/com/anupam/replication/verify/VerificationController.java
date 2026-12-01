package com.anupam.replication.verify;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Compares the configured tables on the two databases. */
@RestController
@RequestMapping("/api/verification")
public class VerificationController {

    private final VerificationService service;

    /**
     * Creates the controller.
     *
     * @param service compares the databases
     */
    public VerificationController(VerificationService service) {
        this.service = service;
    }

    /**
     * Compares row counts and checksums. While replication is running and the source is taking writes, a
     * difference can simply be lag.
     *
     * @return per-table results and the overall verdict
     */
    @GetMapping
    public VerificationResponse verify() {
        VerificationReport report = service.verify();
        return new VerificationResponse(report.consistent(), report.summary(), report.tables());
    }

    /**
     * Response body.
     *
     * @param consistent true if every configured table matches
     * @param summary    ok or the list of differences
     * @param tables     per-table comparison
     */
    public record VerificationResponse(boolean consistent, String summary, java.util.List<TableComparison> tables) {
    }
}

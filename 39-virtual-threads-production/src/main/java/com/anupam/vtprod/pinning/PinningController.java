package com.anupam.vtprod.pinning;

import java.time.Duration;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Runs the pinning demo on demand. Diagnostic endpoint: each call starts a JFR recording.
 *
 * @author Anupam
 */
@RestController
public class PinningController {

    private final PinningDemo demo = new PinningDemo(Duration.ofMillis(25));
    private final PinningDetector detector = new PinningDetector();

    /**
     * Result of a pinning probe.
     *
     * @param mode              the probed variant
     * @param jdkFeatureVersion feature version of the running JDK
     * @param pinnedEvents      number of {@code jdk.VirtualThreadPinned} events observed
     * @param events            the events
     */
    public record PinningResult(String mode, int jdkFeatureVersion, int pinnedEvents,
                                List<PinningDetector.PinnedEvent> events) {
    }

    /**
     * Probes one variant for pinning.
     *
     * @param mode {@code synchronized} or {@code reentrant-lock}
     * @return the probe result, or 400 for an unknown mode
     */
    @GetMapping("/api/pinning/demo")
    public ResponseEntity<PinningResult> probe(@RequestParam String mode) {
        Runnable task;
        switch (mode) {
            case "synchronized" -> task = demo::blockInsideSynchronized;
            case "reentrant-lock" -> task = demo::blockInsideReentrantLock;
            default -> {
                return ResponseEntity.badRequest().build();
            }
        }
        List<PinningDetector.PinnedEvent> events = detector.detect(task);
        return ResponseEntity.ok(new PinningResult(mode, Runtime.version().feature(), events.size(), events));
    }
}

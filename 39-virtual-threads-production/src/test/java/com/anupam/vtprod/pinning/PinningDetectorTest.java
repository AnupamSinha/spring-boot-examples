package com.anupam.vtprod.pinning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pinning behaviour differs by JDK: {@code synchronized} pins on JDK 21 to 23 and does not on
 * JDK 24+ (JEP 491). The {@code ReentrantLock} and no-blocking cases hold on every version, the
 * {@code synchronized} assertions are guarded by assumptions on the JDK feature version.
 */
class PinningDetectorTest {

    private final PinningDetector detector = new PinningDetector();
    private final PinningDemo demo = new PinningDemo(Duration.ofMillis(25));

    @Test
    void reentrantLockNeverPins() {
        List<PinningDetector.PinnedEvent> events = detector.detect(demo::blockInsideReentrantLock);

        assertThat(events).isEmpty();
    }

    @Test
    void taskThatDoesNotBlockProducesNoEvents() {
        assertThat(detector.detect(() -> { })).isEmpty();
    }

    /** Blocking inside a static initializer pins on JDK 21 and on JDK 24+ (JEP 491 does not cover it). */
    static final class BlockingInitializer {
        static {
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        static void touch() {
        }
    }

    @Test
    void detectorSeesPinningCausedByClassInitializerOnEveryJdk() {
        List<PinningDetector.PinnedEvent> events = detector.detect(BlockingInitializer::touch);

        assertThat(events).isNotEmpty();
    }

    @Test
    void synchronizedBlockPinsOnJdk21To23() {
        assumeTrue(Runtime.version().feature() < 24, "JEP 491 removed synchronized pinning in JDK 24");

        List<PinningDetector.PinnedEvent> events = detector.detect(demo::blockInsideSynchronized);

        assertThat(events).isNotEmpty();
        assertThat(events.get(0).topFrames()).anyMatch(f -> f.contains("PinningDemo"));
    }

    @Test
    void synchronizedBlockDoesNotPinOnJdk24Plus() {
        assumeTrue(Runtime.version().feature() >= 24, "synchronized still pins before JDK 24");

        assertThat(detector.detect(demo::blockInsideSynchronized)).isEmpty();
    }
}

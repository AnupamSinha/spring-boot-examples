package com.anupam.vtprod.pinning;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordingFile;

/**
 * Detects virtual-thread pinning by running a task on a virtual thread under a Java Flight Recorder
 * recording and counting {@code jdk.VirtualThreadPinned} events emitted by that thread.
 *
 * <p>The event threshold is set to zero so short blocking calls are reported. Only one detection
 * runs at a time. This starts a JFR recording, so use it for diagnostics, not on a hot path.
 *
 * @author Anupam
 */
public class PinningDetector {

    /** Name of the JFR event emitted when a virtual thread parks while pinned. */
    public static final String PINNED_EVENT = "jdk.VirtualThreadPinned";

    private final ReentrantLock detectionLock = new ReentrantLock();

    /**
     * One recorded pinning event.
     *
     * @param duration  how long the virtual thread was pinned
     * @param topFrames up to ten top stack frames, as {@code Type.method}
     */
    public record PinnedEvent(Duration duration, List<String> topFrames) {
    }

    /**
     * Runs the task on a new virtual thread and returns the pinning events that thread produced.
     *
     * @param task the task to run
     * @return the pinning events, empty if the thread never blocked while pinned
     */
    public List<PinnedEvent> detect(Runnable task) {
        detectionLock.lock();
        try (Recording recording = new Recording()) {
            recording.enable(PINNED_EVENT).withThreshold(Duration.ZERO).withStackTrace();
            recording.start();
            Thread thread = Thread.ofVirtual().name("pinning-probe").start(task);
            thread.join();
            recording.stop();
            return read(recording, thread.threadId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the probe thread", e);
        } finally {
            detectionLock.unlock();
        }
    }

    private static List<PinnedEvent> read(Recording recording, long threadId) {
        Path file = null;
        try {
            file = Files.createTempFile("vt-pinned", ".jfr");
            recording.dump(file);
            return RecordingFile.readAllEvents(file).stream()
                    .filter(e -> PINNED_EVENT.equals(e.getEventType().getName()))
                    .filter(e -> e.getThread() != null && e.getThread().getJavaThreadId() == threadId)
                    .map(PinningDetector::toPinnedEvent)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (file != null) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException ignored) {
                    // temp file cleanup is best effort
                }
            }
        }
    }

    private static PinnedEvent toPinnedEvent(RecordedEvent event) {
        RecordedStackTrace trace = event.getStackTrace();
        List<String> frames = trace == null ? List.of() : trace.getFrames().stream()
                .limit(10)
                .map(PinningDetector::describe)
                .toList();
        return new PinnedEvent(event.getDuration(), frames);
    }

    private static String describe(RecordedFrame frame) {
        return frame.getMethod().getType().getName() + "." + frame.getMethod().getName();
    }
}

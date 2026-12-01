package com.anupam.autoconfig.startup;

import org.springframework.boot.context.metrics.buffering.BufferingApplicationStartup;
import org.springframework.boot.context.metrics.buffering.StartupTimeline;
import org.springframework.core.metrics.ApplicationStartup;
import org.springframework.core.metrics.StartupStep;

import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads the steps recorded by a {@link BufferingApplicationStartup} and reports the slowest ones.
 * <p>
 * The durations reported here are whatever your own run measured. A step's duration includes the
 * time of its child steps, so a parent step is always at least as long as each of its children.
 * Use {@link StepTiming#parentId()} to walk the hierarchy.
 * </p>
 * <p>
 * Reading uses {@link BufferingApplicationStartup#getBufferedTimeline()}, which does not clear the
 * buffer, so the {@code /actuator/startup} endpoint keeps working afterwards.
 * </p>
 *
 * @author Anupam
 */
public final class StartupProfiler {

    private final BufferingApplicationStartup startup;

    /**
     * Creates a profiler for the given buffer.
     *
     * @param startup the buffering startup that Spring recorded into
     */
    public StartupProfiler(BufferingApplicationStartup startup) {
        this.startup = startup;
    }

    /**
     * Creates a profiler if the given startup is a {@link BufferingApplicationStartup}.
     *
     * @param startup the application startup of a context
     * @return a profiler, or empty if startup steps are not being buffered
     */
    public static Optional<StartupProfiler> from(ApplicationStartup startup) {
        if (startup instanceof BufferingApplicationStartup buffering) {
            return Optional.of(new StartupProfiler(buffering));
        }
        return Optional.empty();
    }

    /**
     * Returns the slowest recorded steps, longest first.
     *
     * @param limit maximum number of steps to return, must not be negative
     * @return at most {@code limit} steps ordered by descending duration
     */
    public List<StepTiming> slowest(int limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("limit must not be negative: " + limit);
        }
        StartupTimeline timeline = startup.getBufferedTimeline();
        return timeline.getEvents().stream()
                .map(event -> toTiming(event.getStartupStep(), event.getDuration()))
                .sorted(Comparator.comparing(StepTiming::duration).reversed())
                .limit(limit)
                .toList();
    }

    /**
     * Formats the slowest steps as a multi-line text block.
     *
     * @param limit maximum number of steps to include
     * @return one line per step: duration in milliseconds, name, and the {@code beanName} or
     *         {@code postProcessor} tag when present
     */
    public String format(int limit) {
        StringBuilder text = new StringBuilder("Slowest startup steps (durations include child steps):");
        for (StepTiming step : slowest(limit)) {
            text.append(System.lineSeparator())
                    .append(String.format("  %8d ms  %s", step.duration().toMillis(), step.name()));
            String detail = step.tags().getOrDefault("beanName", step.tags().get("postProcessor"));
            if (detail != null) {
                text.append("  [").append(detail).append(']');
            }
        }
        return text.toString();
    }

    private static StepTiming toTiming(StartupStep step, Duration duration) {
        Map<String, String> tags = new LinkedHashMap<>();
        step.getTags().forEach(tag -> tags.put(tag.getKey(), tag.getValue()));
        return new StepTiming(step.getId(), step.getParentId(), step.getName(), duration, tags);
    }

    /**
     * One recorded startup step.
     *
     * @param id       step id assigned by Spring
     * @param parentId id of the parent step, or {@code null} for a root step
     * @param name     step name, for example {@code spring.beans.instantiate}
     * @param duration time between the step starting and ending, including child steps
     * @param tags     tags recorded on the step, for example {@code beanName}
     */
    public record StepTiming(long id, Long parentId, String name, Duration duration, Map<String, String> tags) {
    }
}

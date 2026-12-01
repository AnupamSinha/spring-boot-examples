package com.anupam.autoconfig.startup;

import com.anupam.autoconfig.startup.StartupProfiler.StepTiming;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.metrics.buffering.BufferingApplicationStartup;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.metrics.ApplicationStartup;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests {@link StartupProfiler}. No assertion depends on how long a step took, only on ordering,
 * limits and structure.
 *
 * @author Anupam
 */
class StartupProfilerTest {

    /** Starts a minimal non-web context with startup buffering on and returns the buffer. */
    private BufferingApplicationStartup runWithBuffering() {
        BufferingApplicationStartup startup = new BufferingApplicationStartup(2048);
        try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(TinyConfig.class)
                .web(WebApplicationType.NONE)
                .bannerMode(org.springframework.boot.Banner.Mode.OFF)
                .applicationStartup(startup)
                .run()) {
            return startup;
        }
    }

    /** Steps are returned longest first and never exceed the limit. */
    @Test
    void shouldReturnStepsSortedByDescendingDurationWithinLimit() {
        StartupProfiler profiler = new StartupProfiler(runWithBuffering());

        List<StepTiming> steps = profiler.slowest(5);

        assertThat(steps).isNotEmpty().hasSizeLessThanOrEqualTo(5);
        assertThat(steps).extracting(StepTiming::duration).isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    /** Spring's own steps are recorded, with a name and an id. */
    @Test
    void shouldRecordSpringStartupSteps() {
        StartupProfiler profiler = new StartupProfiler(runWithBuffering());

        List<StepTiming> all = profiler.slowest(Integer.MAX_VALUE);

        assertThat(all).extracting(StepTiming::name).anyMatch(name -> name.startsWith("spring.boot."));
        assertThat(all).extracting(StepTiming::name).anyMatch(name -> name.startsWith("spring.beans."));
    }

    /** Reading the buffer does not clear it, so the actuator endpoint still sees the same data. */
    @Test
    void shouldNotDrainTheBuffer() {
        BufferingApplicationStartup startup = runWithBuffering();
        StartupProfiler profiler = new StartupProfiler(startup);

        int first = profiler.slowest(Integer.MAX_VALUE).size();
        int second = profiler.slowest(Integer.MAX_VALUE).size();

        assertThat(first).isPositive().isEqualTo(second);
        assertThat(startup.getBufferedTimeline().getEvents()).hasSize(first);
    }

    /** A limit of zero returns nothing and the formatted text still has its header. */
    @Test
    void shouldFormatReport() {
        StartupProfiler profiler = new StartupProfiler(runWithBuffering());

        assertThat(profiler.slowest(0)).isEmpty();
        assertThat(profiler.format(3)).startsWith("Slowest startup steps");
        assertThat(profiler.format(3).lines().count()).isBetween(2L, 4L);
    }

    /** A negative limit is rejected. */
    @Test
    void shouldRejectNegativeLimit() {
        StartupProfiler profiler = new StartupProfiler(new BufferingApplicationStartup(16));

        assertThatThrownBy(() -> profiler.slowest(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    /** {@code from} only wraps a buffering startup. */
    @Test
    void shouldCreateProfilerOnlyForBufferingStartup() {
        assertThat(StartupProfiler.from(new BufferingApplicationStartup(16))).isPresent();
        assertThat(StartupProfiler.from(ApplicationStartup.DEFAULT)).isEqualTo(Optional.empty());
    }

    @Configuration(proxyBeanMethods = false)
    static class TinyConfig {

        @Bean
        String greeting() {
            return "hello";
        }
    }
}

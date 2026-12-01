package com.anupam.listennotify.listen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class BackoffTest {

    @Test
    void doublesUntilMaxThenStays() {
        Backoff b = new Backoff(Duration.ofMillis(100), Duration.ofMillis(350));
        assertThat(b.nextDelay()).isEqualTo(Duration.ofMillis(100));
        assertThat(b.nextDelay()).isEqualTo(Duration.ofMillis(200));
        assertThat(b.nextDelay()).isEqualTo(Duration.ofMillis(350));
        assertThat(b.nextDelay()).isEqualTo(Duration.ofMillis(350));
    }

    @Test
    void resetReturnsToInitial() {
        Backoff b = new Backoff(Duration.ofMillis(100), Duration.ofSeconds(5));
        b.nextDelay();
        b.nextDelay();
        b.reset();
        assertThat(b.nextDelay()).isEqualTo(Duration.ofMillis(100));
    }

    @Test
    void rejectsBadConfiguration() {
        assertThatThrownBy(() -> new Backoff(Duration.ZERO, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Backoff(Duration.ofSeconds(2), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

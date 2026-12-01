package com.anupam.listennotify.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under the {@code listen.*} prefix.
 *
 * @param enabled        start the listener on application start
 * @param channel        NOTIFY channel to LISTEN on
 * @param pollTimeout    how long one poll blocks
 * @param backoffInitial first reconnect delay
 * @param backoffMax     maximum reconnect delay
 * @param recentCapacity delivered ids remembered for de-duplication
 * @author Anupam
 */
@ConfigurationProperties(prefix = "listen")
public record ListenProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("notifications_channel") String channel,
        @DefaultValue("1s") Duration pollTimeout,
        @DefaultValue("500ms") Duration backoffInitial,
        @DefaultValue("30s") Duration backoffMax,
        @DefaultValue("1000") int recentCapacity) {
}

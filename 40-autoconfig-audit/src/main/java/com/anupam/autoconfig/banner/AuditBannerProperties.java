package com.anupam.autoconfig.banner;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Properties of the example auto-configuration, bound from {@code autoconfig-audit.banner.*}.
 *
 * @author Anupam
 */
@ConfigurationProperties(prefix = "autoconfig-audit.banner")
public class AuditBannerProperties {

    /** Whether the {@link AuditBanner} bean is created. Opt-in: absent means disabled. */
    private boolean enabled;

    /** Text rendered by the default {@link AuditBanner}. */
    private String message = "auto-configuration audit";

    /**
     * Returns whether the banner is enabled.
     *
     * @return {@code true} if enabled
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Sets whether the banner is enabled.
     *
     * @param enabled the flag
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Returns the banner message.
     *
     * @return the message
     */
    public String getMessage() {
        return message;
    }

    /**
     * Sets the banner message.
     *
     * @param message the message
     */
    public void setMessage(String message) {
        this.message = message;
    }
}

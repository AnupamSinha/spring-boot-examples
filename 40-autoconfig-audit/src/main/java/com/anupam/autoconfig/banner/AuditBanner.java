package com.anupam.autoconfig.banner;

/**
 * A tiny bean produced by {@link AuditBannerAutoConfiguration}. Applications can replace it by
 * declaring their own {@code AuditBanner} bean.
 *
 * @author Anupam
 */
public class AuditBanner {

    private final String message;

    /**
     * Creates a banner.
     *
     * @param message text to render
     */
    public AuditBanner(String message) {
        this.message = message;
    }

    /**
     * Renders the banner line.
     *
     * @return the banner text
     */
    public String render() {
        return "[audit] " + message;
    }
}

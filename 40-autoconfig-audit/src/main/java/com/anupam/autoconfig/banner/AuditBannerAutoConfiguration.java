package com.anupam.autoconfig.banner;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * A small custom auto-configuration, written as a teaching example of the three pieces the post
 * describes: a registration in {@code AutoConfiguration.imports}, a property condition, and a
 * back-off condition.
 * <ul>
 *   <li>Registered in
 *   {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}.
 *   Spring Boot's component scan skips classes listed there, so it is not picked up twice.</li>
 *   <li>{@link ConditionalOnProperty}: active only when {@code autoconfig-audit.banner.enabled=true}.
 *   With no {@code matchIfMissing}, an absent property means off.</li>
 *   <li>{@link ConditionalOnMissingBean}: if the application defines its own {@link AuditBanner},
 *   the default one is not created.</li>
 * </ul>
 *
 * @author Anupam
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "autoconfig-audit.banner", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AuditBannerProperties.class)
public class AuditBannerAutoConfiguration {

    /**
     * Creates the default banner from the bound properties.
     *
     * @param properties bound {@code autoconfig-audit.banner.*} properties
     * @return the default banner
     */
    @Bean
    @ConditionalOnMissingBean
    public AuditBanner auditBanner(AuditBannerProperties properties) {
        return new AuditBanner(properties.getMessage());
    }
}

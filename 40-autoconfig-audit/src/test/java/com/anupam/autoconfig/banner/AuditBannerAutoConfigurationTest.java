package com.anupam.autoconfig.banner;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the example auto-configuration in isolation with {@link ApplicationContextRunner}, so no
 * web server or database is started.
 *
 * @author Anupam
 */
class AuditBannerAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AuditBannerAutoConfiguration.class));

    /** The property turns the auto-configuration on and binds the message. */
    @Test
    void shouldCreateBannerWhenEnabled() {
        runner.withPropertyValues("autoconfig-audit.banner.enabled=true", "autoconfig-audit.banner.message=hello")
                .run(context -> {
                    assertThat(context).hasSingleBean(AuditBanner.class);
                    assertThat(context.getBean(AuditBanner.class).render()).isEqualTo("[audit] hello");
                });
    }

    /** An explicit {@code false} keeps the auto-configuration off. */
    @Test
    void shouldNotCreateBannerWhenDisabled() {
        runner.withPropertyValues("autoconfig-audit.banner.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(AuditBanner.class));
    }

    /** With no property at all the auto-configuration is off, because it is opt-in. */
    @Test
    void shouldNotCreateBannerWhenPropertyMissing() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(AuditBanner.class);
            assertThat(context).doesNotHaveBean(AuditBannerProperties.class);
        });
    }

    /** A user-defined bean replaces the default one ({@code @ConditionalOnMissingBean}). */
    @Test
    void shouldBackOffWhenUserDefinesOwnBanner() {
        runner.withUserConfiguration(CustomBannerConfig.class)
                .withPropertyValues("autoconfig-audit.banner.enabled=true", "autoconfig-audit.banner.message=ignored")
                .run(context -> {
                    assertThat(context).hasSingleBean(AuditBanner.class);
                    assertThat(context.getBean(AuditBanner.class).render()).isEqualTo("[audit] custom");
                });
    }

    /** The class is registered in the {@code AutoConfiguration.imports} file and is an auto-configuration. */
    @Test
    void shouldBeRegisteredInImportsFile() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()).getCandidates())
                .contains(AuditBannerAutoConfiguration.class.getName());
        assertThat(AuditBannerAutoConfiguration.class).hasAnnotation(AutoConfiguration.class);
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomBannerConfig {

        @Bean
        AuditBanner customBanner() {
            return new AuditBanner("custom");
        }
    }
}

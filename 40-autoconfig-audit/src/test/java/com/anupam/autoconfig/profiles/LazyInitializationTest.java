package com.anupam.autoconfig.profiles;

import com.anupam.autoconfig.product.ProductReportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Shows what {@code spring.main.lazy-initialization=true} changes: a singleton is not created
 * until it is first requested, and a creation failure moves from startup to first use.
 *
 * @author Anupam
 */
@SpringBootTest(properties = "spring.main.lazy-initialization=true")
class LazyInitializationTest {

    @Autowired
    private ConfigurableApplicationContext context;

    /** The report service is defined but its singleton does not exist until something asks for it. */
    @Test
    void shouldNotCreateBeanUntilFirstUse() {
        assertThat(context.getBeanFactory().containsBeanDefinition("productReportService")).isTrue();
        assertThat(context.getBeanFactory().containsSingleton("productReportService")).isFalse();

        ProductReportService service = context.getBean(ProductReportService.class);

        assertThat(service).isNotNull();
        assertThat(context.getBeanFactory().containsSingleton("productReportService")).isTrue();
    }

    /**
     * The pitfall: a bean whose constructor throws starts fine under lazy initialization and only
     * fails when first used. Eagerly, the same configuration fails to start.
     */
    @Test
    void shouldSurfaceCreationFailureAtFirstUseWhenLazy() {
        try (ConfigurableApplicationContext lazy = builder().properties("spring.main.lazy-initialization=true").run()) {
            assertThat(lazy.isRunning()).isTrue();
            assertThatThrownBy(() -> lazy.getBean(FragileConfig.FragileService.class))
                    .isInstanceOf(BeanCreationException.class);
        }

        assertThatThrownBy(() -> builder().properties("spring.main.lazy-initialization=false").run())
                .isInstanceOf(BeanCreationException.class);
    }

    private static SpringApplicationBuilder builder() {
        return new SpringApplicationBuilder(FragileConfig.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF);
    }
}

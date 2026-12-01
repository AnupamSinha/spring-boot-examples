package com.anupam.autoconfig.profiles;

import com.anupam.autoconfig.product.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport;
import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport.ConditionAndOutcomes;
import org.springframework.boot.autoconfigure.jmx.JmxAutoConfiguration;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jmx.export.MBeanExporter;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * With the {@code slim} profile, {@code spring.autoconfigure.exclude} removes the mail and JMX
 * auto-configurations. The beans they create in {@link DefaultProfileAutoConfigurationTest} are
 * absent here, while the rest of the application is unaffected.
 *
 * @author Anupam
 */
@SpringBootTest
@ActiveProfiles("slim")
class SlimProfileExclusionTest {

    @Autowired
    private ConfigurableApplicationContext context;

    /** No {@link JavaMailSender} exists. */
    @Test
    void shouldNotCreateMailSender() {
        assertThat(context.getBeansOfType(JavaMailSender.class)).isEmpty();
    }

    /** No {@link MBeanExporter} exists. */
    @Test
    void shouldNotCreateMBeanExporter() {
        assertThat(context.getBeansOfType(MBeanExporter.class)).isEmpty();
    }

    /** The report records both classes as user exclusions and neither is a positive match. */
    @Test
    void shouldRecordExclusionsInConditionsReport() {
        ConditionEvaluationReport report = ConditionEvaluationReport.get(context.getBeanFactory());

        assertThat(report.getExclusions())
                .contains(MailSenderAutoConfiguration.class.getName(), JmxAutoConfiguration.class.getName());
        for (Class<?> excluded : new Class<?>[] {MailSenderAutoConfiguration.class, JmxAutoConfiguration.class}) {
            ConditionAndOutcomes outcomes = report.getConditionAndOutcomesBySource().get(excluded.getName());
            assertThat(outcomes == null || !outcomes.isFullMatch())
                    .as("%s must not be a positive match", excluded.getSimpleName())
                    .isTrue();
        }
    }

    /** Unrelated auto-configuration still works: the JPA repository is there. */
    @Test
    void shouldKeepUnrelatedBeans() {
        assertThat(context.getBeansOfType(ProductRepository.class)).hasSize(1);
    }
}

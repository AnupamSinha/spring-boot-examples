package com.anupam.autoconfig.profiles;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport;
import org.springframework.boot.autoconfigure.jmx.JmxAutoConfiguration;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jmx.export.MBeanExporter;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Baseline for {@link SlimProfileExclusionTest}: with the default configuration the mail and JMX
 * auto-configurations match and create their beans. Asserts on bean presence and on the conditions
 * report only, never on time.
 *
 * @author Anupam
 */
@SpringBootTest(properties = "spring.jmx.enabled=true")
class DefaultProfileAutoConfigurationTest {

    @Autowired
    private ConfigurableApplicationContext context;

    /** The mail auto-configuration creates a {@link JavaMailSender} because {@code spring.mail.host} is set. */
    @Test
    void shouldCreateMailSender() {
        assertThat(context.getBeansOfType(JavaMailSender.class)).hasSize(1);
    }

    /** The JMX auto-configuration creates an MBean exporter because {@code spring.jmx.enabled=true}. */
    @Test
    void shouldCreateMBeanExporter() {
        assertThat(context.getBeansOfType(MBeanExporter.class)).isNotEmpty();
    }

    /** The conditions report lists both auto-configurations as full matches and has no exclusions. */
    @Test
    void shouldReportBothAsPositiveMatchesWithoutExclusions() {
        ConditionEvaluationReport report = ConditionEvaluationReport.get(context.getBeanFactory());

        assertThat(report.getConditionAndOutcomesBySource().get(MailSenderAutoConfiguration.class.getName()).isFullMatch())
                .isTrue();
        assertThat(report.getConditionAndOutcomesBySource().get(JmxAutoConfiguration.class.getName()).isFullMatch())
                .isTrue();
        assertThat(report.getExclusions()).isEmpty();
    }
}

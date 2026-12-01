package com.anupam.autoconfig.audit;

import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport;
import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport.ConditionAndOutcomes;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Summarises the {@link ConditionEvaluationReport} of the running context and counts bean
 * definitions by the package of their type.
 * <p>
 * This is the same data that {@code --debug} prints and that {@code /actuator/conditions}
 * serves, reduced to counts and class names so it is easy to log or assert on.
 * </p>
 * <p>
 * Differences from reading the report directly:
 * </p>
 * <ul>
 *   <li>Only entries whose source is a class are counted as matches. The report also holds
 *   entries for individual {@code @Bean} methods, written {@code Class#method}; those are
 *   ignored here.</li>
 *   <li>The package counts use {@link ConfigurableListableBeanFactory#getType(String, boolean)}
 *   with {@code allowFactoryBeanInit=false}, so no bean is instantiated. The type can be
 *   {@code null} for a few definitions; those are counted under {@code (unknown)}.</li>
 * </ul>
 *
 * @author Anupam
 */
@Component
public class AutoConfigAuditService {

    /** Package label used when a bean type cannot be determined without creating the bean. */
    public static final String UNKNOWN_PACKAGE = "(unknown)";

    private final ConfigurableListableBeanFactory beanFactory;

    /**
     * Creates the service.
     *
     * @param beanFactory the bean factory of the running context
     */
    public AutoConfigAuditService(ConfigurableListableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    /**
     * Builds a summary of the conditions report and of the bean definitions.
     *
     * @param topPackages how many packages to list in {@link AuditSummary#beansByPackage()}
     * @return the summary
     */
    public AuditSummary summarize(int topPackages) {
        ConditionEvaluationReport report = ConditionEvaluationReport.get(beanFactory);
        Map<String, ConditionAndOutcomes> bySource = report.getConditionAndOutcomesBySource();

        List<String> positive = bySource.entrySet().stream()
                .filter(entry -> isClassSource(entry.getKey()) && entry.getValue().isFullMatch())
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        List<String> negative = bySource.entrySet().stream()
                .filter(entry -> isClassSource(entry.getKey()) && !entry.getValue().isFullMatch())
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        List<String> exclusions = report.getExclusions().stream().sorted().toList();

        return new AuditSummary(
                beanFactory.getBeanDefinitionCount(),
                positive.size(),
                negative.size(),
                positive,
                negative,
                exclusions,
                beansByPackage(topPackages));
    }

    /**
     * Counts bean definitions by the package of their type, largest first.
     *
     * @param limit maximum number of packages to return
     * @return package name to bean count, ordered by descending count then package name
     */
    public Map<String, Long> beansByPackage(int limit) {
        Map<String, Long> counts = new TreeMap<>();
        for (String name : beanFactory.getBeanDefinitionNames()) {
            Class<?> type = beanFactory.getType(name, false);
            String packageName = type == null ? UNKNOWN_PACKAGE : ClassUtils.getUserClass(type).getPackageName();
            counts.merge(packageName, 1L, Long::sum);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(limit)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                        (a, b) -> a, LinkedHashMap::new));
    }

    private static boolean isClassSource(String source) {
        return source.indexOf('#') < 0;
    }

    /**
     * Result of {@link #summarize(int)}.
     *
     * @param beanDefinitionCount number of bean definitions in the context
     * @param positiveMatchCount  number of class-level sources whose conditions all matched
     * @param negativeMatchCount  number of class-level sources with at least one failed condition
     * @param positiveMatches     class names of the positive matches, sorted
     * @param negativeMatches     class names of the negative matches, sorted
     * @param exclusions          auto-configuration classes excluded by the user, sorted
     * @param beansByPackage      bean definition counts per type package, largest first
     */
    public record AuditSummary(
            int beanDefinitionCount,
            int positiveMatchCount,
            int negativeMatchCount,
            List<String> positiveMatches,
            List<String> negativeMatches,
            List<String> exclusions,
            Map<String, Long> beansByPackage) {
    }
}

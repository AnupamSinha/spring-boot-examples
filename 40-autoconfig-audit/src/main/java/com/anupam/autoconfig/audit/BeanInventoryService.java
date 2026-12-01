package com.anupam.autoconfig.audit;

import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Groups the context's bean definitions by the class that defines them and classifies each
 * group as application, auto-configuration or other.
 * <p>
 * <strong>This is a heuristic.</strong> Spring does not record "which auto-configuration
 * created this bean" as a first-class fact, so the service reconstructs it:
 * </p>
 * <ol>
 *   <li>Defining class: for a {@code @Bean} method, the class that declares the method; otherwise
 *   the bean class of the factory bean, otherwise the bean's own class name, otherwise the class
 *   parsed from {@link BeanDefinition#getResourceDescription()}.</li>
 *   <li>The outer class of the defining class (the part before the first {@code $}) is looked up
 *   in the {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}
 *   files on the classpath. A match means {@link Category#AUTO_CONFIGURATION}.</li>
 *   <li>Otherwise, a defining class inside one of the application's packages (from
 *   {@link AutoConfigurationPackages}) means {@link Category#APPLICATION}.</li>
 *   <li>Everything else, such as Spring's own infrastructure processors, is
 *   {@link Category#OTHER}.</li>
 * </ol>
 * <p>
 * Known limits: beans registered by an {@code ImportBeanDefinitionRegistrar} (for example the
 * properties beans from {@code @EnableConfigurationProperties}) are attributed to their own class,
 * not to the configuration that imported them. Singletons registered directly with
 * {@code registerSingleton} have no bean definition and do not appear. Use the result as a guide
 * and confirm with {@code /actuator/conditions}.
 * </p>
 *
 * @author Anupam
 */
@Component
public class BeanInventoryService {

    /** Label used when no defining class can be determined. */
    public static final String UNKNOWN_CLASS = "(unknown)";

    private static final Pattern RESOURCE_CLASS = Pattern.compile("\\[(.+?)\\.class]");

    private final ConfigurableListableBeanFactory beanFactory;

    /**
     * Creates the service.
     *
     * @param beanFactory the bean factory of the running context
     */
    public BeanInventoryService(ConfigurableListableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    /** Where a bean definition most likely comes from. */
    public enum Category {
        /** Defined by a class inside the application's own packages. */
        APPLICATION,
        /** Defined by a class listed in an {@code AutoConfiguration.imports} file. */
        AUTO_CONFIGURATION,
        /** Defined by anything else, typically Spring Framework infrastructure. */
        OTHER
    }

    /**
     * Builds the inventory of all bean definitions.
     *
     * @return the inventory, groups ordered by category and then by descending bean count
     */
    public Inventory inventory() {
        Set<String> autoConfigurations = new HashSet<>(
                ImportCandidates.load(AutoConfiguration.class, beanFactory.getBeanClassLoader()).getCandidates());
        List<String> applicationPackages = applicationPackages();

        Map<String, List<String>> beansByDefiningClass = new TreeMap<>();
        for (String name : beanFactory.getBeanDefinitionNames()) {
            String definingClass = definingClass(beanFactory.getBeanDefinition(name));
            beansByDefiningClass.computeIfAbsent(definingClass, key -> new ArrayList<>()).add(name);
        }

        Map<Category, Integer> totals = new EnumMap<>(Category.class);
        for (Category category : Category.values()) {
            totals.put(category, 0);
        }
        List<Group> groups = new ArrayList<>();
        beansByDefiningClass.forEach((definingClass, names) -> {
            Category category = classify(definingClass, autoConfigurations, applicationPackages);
            totals.merge(category, names.size(), Integer::sum);
            groups.add(new Group(definingClass, category, names.size(), names.stream().sorted().toList()));
        });
        groups.sort(Comparator.comparing(Group::category)
                .thenComparing(Comparator.comparingInt(Group::beanCount).reversed())
                .thenComparing(Group::definingClass));
        return new Inventory(totals, groups);
    }

    /**
     * Determines the class that defines a bean definition, following the order described in the
     * class documentation.
     *
     * @param definition the bean definition
     * @return the class name, or {@link #UNKNOWN_CLASS}
     */
    String definingClass(BeanDefinition definition) {
        if (definition instanceof AnnotatedBeanDefinition annotated
                && annotated.getFactoryMethodMetadata() != null) {
            return annotated.getFactoryMethodMetadata().getDeclaringClassName();
        }
        String factoryBeanName = definition.getFactoryBeanName();
        if (factoryBeanName != null && beanFactory.containsBeanDefinition(factoryBeanName)) {
            String factoryClass = beanFactory.getBeanDefinition(factoryBeanName).getBeanClassName();
            if (factoryClass != null) {
                return factoryClass;
            }
        }
        if (definition.getBeanClassName() != null) {
            return definition.getBeanClassName();
        }
        String resource = definition.getResourceDescription();
        if (resource != null) {
            Matcher matcher = RESOURCE_CLASS.matcher(resource);
            if (matcher.find()) {
                return matcher.group(1).replace('/', '.');
            }
        }
        return UNKNOWN_CLASS;
    }

    private static Category classify(String definingClass, Set<String> autoConfigurations,
            List<String> applicationPackages) {
        int nested = definingClass.indexOf('$');
        String outer = nested < 0 ? definingClass : definingClass.substring(0, nested);
        if (autoConfigurations.contains(outer)) {
            return Category.AUTO_CONFIGURATION;
        }
        for (String applicationPackage : applicationPackages) {
            if (definingClass.startsWith(applicationPackage + ".")) {
                return Category.APPLICATION;
            }
        }
        return Category.OTHER;
    }

    private List<String> applicationPackages() {
        try {
            return AutoConfigurationPackages.get(beanFactory);
        } catch (IllegalStateException ex) {
            return List.of();
        }
    }

    /**
     * Beans defined by one class.
     *
     * @param definingClass class that defines the beans, as determined by the heuristic
     * @param category      the heuristic classification
     * @param beanCount     number of bean definitions in the group
     * @param beanNames     sorted bean names
     */
    public record Group(String definingClass, Category category, int beanCount, List<String> beanNames) {
    }

    /**
     * Result of {@link #inventory()}.
     *
     * @param totals bean definition count per category
     * @param groups beans grouped by defining class
     */
    public record Inventory(Map<Category, Integer> totals, List<Group> groups) {
    }
}

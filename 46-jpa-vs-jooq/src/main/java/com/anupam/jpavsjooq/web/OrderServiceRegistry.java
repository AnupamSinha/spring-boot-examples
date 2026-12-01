package com.anupam.jpavsjooq.web;

import com.anupam.jpavsjooq.domain.OrderService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Looks up an {@link OrderService} by its {@link OrderService#implementationName() name}.
 *
 * @author Anupam
 */
@Component
public class OrderServiceRegistry {

    private final Map<String, OrderService> byName;

    /**
     * Creates the registry from every {@link OrderService} bean.
     *
     * @param services all implementations
     */
    public OrderServiceRegistry(List<OrderService> services) {
        this.byName = services.stream()
                .collect(Collectors.toUnmodifiableMap(OrderService::implementationName, Function.identity()));
    }

    /**
     * Finds an implementation.
     *
     * @param name implementation name
     * @return the service, or empty for an unknown name
     */
    public Optional<OrderService> find(String name) {
        return Optional.ofNullable(byName.get(name));
    }

    /**
     * Returns the available names.
     *
     * @return sorted implementation names
     */
    public List<String> names() {
        return byName.keySet().stream().sorted().toList();
    }
}

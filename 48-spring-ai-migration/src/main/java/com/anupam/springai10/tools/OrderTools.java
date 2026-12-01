package com.anupam.springai10.tools;

import com.anupam.springai10.domain.OrderService;
import com.anupam.springai10.domain.OrderView;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Tools the support bot can call.
 *
 * <p>Milestone-era code exposed a {@code FunctionCallback} bean wrapped around a {@code Function}.
 * In 1.0 GA the class is a plain object with {@link Tool}-annotated methods. {@code ChatClient}
 * turns each annotated method into a {@code ToolCallback} when the object is passed to
 * {@code defaultTools(...)} or {@code tools(...)}.
 */
@Component
public class OrderTools {

    private final OrderService orderService;

    /**
     * Creates the tools.
     *
     * @param orderService the order lookup
     */
    public OrderTools(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * Looks up one order for the model.
     *
     * <p>The description is what the model reads to decide when to call the tool. If it is omitted,
     * the method name is used instead.
     *
     * @param orderId the order ID taken from the customer message
     * @return a small view of the order
     */
    @Tool(description = "Look up one order by its ID and return its status, total in cents and customer email.")
    public OrderView lookupOrder(
            @ToolParam(description = "Order ID such as ORD-1042") String orderId) {
        return orderService.lookup(orderId);
    }
}

package com.anupam.ollama.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Read-only tools the model may call. Arguments come from the model, so they are validated like any other
 * untrusted input, and the error text is written so the model can correct itself.
 */
@Component
public class OrderTools {

    private final OrderRepository orders;

    /**
     * Creates the tools.
     *
     * @param orders the order store
     */
    public OrderTools(OrderRepository orders) {
        this.orders = orders;
    }

    /**
     * Looks up an order status.
     *
     * @param orderId the order id as digits
     * @return a short plain-text result
     */
    @Tool(description = "Look up the status of an order by its numeric ID.")
    public String findOrder(@ToolParam(description = "Order ID, digits only, for example 10482") String orderId) {
        if (orderId == null || !orderId.matches("\\d{1,12}")) {
            return "Invalid order ID. Provide digits only.";
        }
        return orders.findById(Long.parseLong(orderId))
                .map(o -> "Order " + o.id() + " is " + o.status())
                .orElse("No order found with ID " + orderId);
    }
}

package com.anupam.agent.tool;

import com.anupam.agent.order.Order;
import com.anupam.agent.order.OrderRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** Read-only tool: looks up one of the caller's orders. */
@Component
public class OrderLookupTool extends AbstractAgentTool {

    /**
     * Compact view of an order. Only the fields the model needs, so a full row never leaks.
     *
     * @param orderId    the order id
     * @param status     current status
     * @param totalCents total in cents
     * @param createdAt  creation time, ISO-8601
     */
    public record OrderView(long orderId, String status, long totalCents, String createdAt) {
    }

    private final OrderRepository orders;

    /** Creates the tool. */
    public OrderLookupTool(OrderRepository orders) {
        this.orders = orders;
    }

    /**
     * Looks up an order that belongs to the authenticated user.
     * A missing order and another user's order give the same answer, so ids cannot be probed.
     */
    @Tool(name = "lookupOrder", description = "Look up one of the user's orders by its numeric ID. "
            + "Returns status, total in cents and creation time. Does not return payment details.")
    public OrderView lookupOrder(
            @ToolParam(description = "Order ID, digits only, for example 48213") String orderId,
            ToolContext toolContext) {
        String user = userId(toolContext);
        Order order = orders.findOwned(Long.parseLong(orderId), user)
                .orElseThrow(() -> new ToolFailureException("Order not found: " + orderId));
        return new OrderView(order.id(), order.status(), order.totalCents(), order.createdAt().toString());
    }

    @Override
    public void validateArguments(JsonNode arguments) {
        requireDigits(arguments, "orderId");
    }
}

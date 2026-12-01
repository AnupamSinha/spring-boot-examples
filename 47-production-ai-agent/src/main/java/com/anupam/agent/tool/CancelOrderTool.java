package com.anupam.agent.tool;

import com.anupam.agent.order.Order;
import com.anupam.agent.order.OrderRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * State-changing tool: cancels one of the caller's orders. It requires approval, so the
 * orchestrator never runs it without a human decision. It is also idempotent: cancelling an
 * already cancelled order succeeds without changing anything.
 */
@Component
public class CancelOrderTool extends AbstractAgentTool {

    /**
     * Result of a cancellation.
     *
     * @param orderId the order id
     * @param status  status after the call
     */
    public record CancelResult(long orderId, String status) {
    }

    private final OrderRepository orders;

    /** Creates the tool. */
    public CancelOrderTool(OrderRepository orders) {
        this.orders = orders;
    }

    /** Cancels an order that is PENDING or PAID and belongs to the authenticated user. */
    @Tool(name = "cancelOrder", description = "Cancel one of the user's orders that has not shipped yet. "
            + "Changes the order. The user is asked to confirm before it runs.")
    public CancelResult cancelOrder(
            @ToolParam(description = "Order ID, digits only, for example 48213") String orderId,
            ToolContext toolContext) {
        String user = userId(toolContext);
        long id = Long.parseLong(orderId);
        Order order = orders.findOwned(id, user)
                .orElseThrow(() -> new ToolFailureException("Order not found: " + orderId));
        if ("CANCELLED".equals(order.status())) {
            return new CancelResult(id, "CANCELLED");
        }
        if (!orders.cancel(id, user)) {
            throw new ToolFailureException("Order " + orderId + " cannot be cancelled in status " + order.status());
        }
        return new CancelResult(id, "CANCELLED");
    }

    @Override
    public void validateArguments(JsonNode arguments) {
        requireDigits(arguments, "orderId");
    }

    @Override
    public boolean requiresApproval() {
        return true;
    }
}

package com.anupam.ollama.tools;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

class OrderToolsTest {

    private final OrderTools tools = new OrderTools(new OrderRepository());

    @Test
    void findsAKnownOrder() {
        assertThat(tools.findOrder("10482")).isEqualTo("Order 10482 is SHIPPED");
    }

    @Test
    void reportsAnUnknownOrderInPlainText() {
        assertThat(tools.findOrder("99999")).isEqualTo("No order found with ID 99999");
    }

    @Test
    void rejectsArgumentsTheModelMadeUp() {
        assertThat(tools.findOrder("ORD-1; DROP TABLE orders")).startsWith("Invalid order ID");
        assertThat(tools.findOrder("")).startsWith("Invalid order ID");
        assertThat(tools.findOrder(null)).startsWith("Invalid order ID");
        assertThat(tools.findOrder("1234567890123")).startsWith("Invalid order ID");
    }

    @Test
    void toolAnnotationProducesANameAndASchemaWithTheParameter() {
        ToolCallback[] callbacks = ToolCallbacks.from(tools);

        assertThat(callbacks).hasSize(1);
        assertThat(callbacks[0].getToolDefinition().name()).isEqualTo("findOrder");
        assertThat(callbacks[0].getToolDefinition().description()).contains("status of an order");
        assertThat(callbacks[0].getToolDefinition().inputSchema()).contains("orderId").contains("digits only");
    }
}

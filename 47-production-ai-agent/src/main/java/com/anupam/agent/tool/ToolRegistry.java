package com.anupam.agent.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

/** Holds every registered {@link AgentTool} by name. */
@Component
public class ToolRegistry {

    private final Map<String, AgentTool> byName = new LinkedHashMap<>();

    /** Builds the registry from all {@link AgentTool} beans. Duplicate names fail at startup. */
    public ToolRegistry(List<AgentTool> tools) {
        for (AgentTool tool : tools) {
            if (byName.putIfAbsent(tool.name(), tool) != null) {
                throw new IllegalStateException("Duplicate tool name: " + tool.name());
            }
        }
    }

    /** Finds a tool by the name the model used. */
    public Optional<AgentTool> find(String name) {
        return Optional.ofNullable(name == null ? null : byName.get(name));
    }

    /** The callbacks to send to the model as tool definitions. */
    public List<ToolCallback> callbacks() {
        return byName.values().stream().map(AgentTool::callback).toList();
    }

    /** Registered tool names, in registration order. */
    public List<String> names() {
        return List.copyOf(byName.keySet());
    }
}

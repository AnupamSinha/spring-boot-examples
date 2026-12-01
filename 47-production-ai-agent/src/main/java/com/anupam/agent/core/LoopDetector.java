package com.anupam.agent.core;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;

/**
 * Detects a model that keeps repeating the same tool call. Create one per request.
 *
 * <p>With {@code allowedRepeats = 1}: the first call runs, one identical repeat still runs (a retry
 * after a transient failure is legitimate), the next identical call gets an intervention message
 * instead of running, and the one after that stops the request.
 *
 * <p>Calls are compared by tool name and canonical arguments, so key order and whitespace in the
 * JSON do not hide a repeat.
 */
public final class LoopDetector {

    /** What to do with a tool call. */
    public enum Verdict {
        /** Run the tool. */
        ALLOW,
        /** Do not run it; tell the model it is repeating itself. */
        INTERVENE,
        /** Give up on the request. */
        STOP
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final int allowedRepeats;
    private final Map<String, Integer> seen = new HashMap<>();

    /** Creates a detector that allows the given number of identical repeats. */
    public LoopDetector(int allowedRepeats) {
        this.allowedRepeats = allowedRepeats;
    }

    /** Records a call and returns what to do with it. */
    public Verdict check(String toolName, String arguments) {
        int count = seen.merge(toolName + ":" + canonical(arguments), 1, Integer::sum);
        int executions = 1 + allowedRepeats;
        if (count <= executions) {
            return Verdict.ALLOW;
        }
        return count == executions + 1 ? Verdict.INTERVENE : Verdict.STOP;
    }

    /** Re-serializes JSON with sorted object keys. Non-JSON input is returned unchanged. */
    static String canonical(String arguments) {
        if (arguments == null) {
            return "";
        }
        try {
            return sort(MAPPER.readTree(arguments)).toString();
        } catch (JsonProcessingException e) {
            return arguments;
        }
    }

    private static JsonNode sort(JsonNode node) {
        if (node.isObject()) {
            TreeMap<String, JsonNode> sorted = new TreeMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                sorted.put(field.getKey(), sort(field.getValue()));
            }
            ObjectNode result = MAPPER.createObjectNode();
            sorted.forEach(result::set);
            return result;
        }
        if (node.isArray()) {
            var array = MAPPER.createArrayNode();
            node.forEach(child -> array.add(sort(child)));
            return array;
        }
        return node;
    }
}

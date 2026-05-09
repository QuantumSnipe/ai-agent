package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Registry that holds all available tools.
 * 
 * Analogy: Think of this like a weapon inventory in Bloodborne.
 * The Hunter (agent) doesn't carry infinite weapons — they have a specific set
 * equipped and ready. The registry is that inventory.
 * 
 * When we send a request to Claude, we serialize this registry into the
 * "tools" array that the API expects.
 */
public class ToolRegistry {

    private final Map<String, Tool> tools = new HashMap<>();

    public void register(Tool tool) {
        tools.put(tool.getName(), tool);
        System.out.println("  [Registry] Registered tool: " + tool.getName());
    }

    /**
     * Look up a tool by name. The LLM returns the name it wants to call,
     * and we find the matching Tool object here.
     */
    public Tool get(String name) {
        return tools.get(name);
    }

    /**
     * Convert all registered tools into the JSON array format
     * that the Anthropic API expects.
     * 
     * Each tool becomes:
     * {
     *   "name": "...",
     *   "description": "...",
     *   "input_schema": { ... }
     * }
     */
    public JsonArray toApiJson() {
        JsonArray array = new JsonArray();
        for (Tool tool : tools.values()) {
            JsonObject toolJson = new JsonObject();
            toolJson.addProperty("name", tool.getName());
            toolJson.addProperty("description", tool.getDescription());
            toolJson.add("input_schema", tool.getInputSchema());
            array.add(toolJson);
        }
        return array;
    }

    public int size() {
        return tools.size();
    }
}

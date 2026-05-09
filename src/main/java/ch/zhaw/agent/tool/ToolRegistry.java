package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;

/**
 * ToolRegistry manages a collection of tools and provides functionality to register tools,
 * retrieve them by name, and convert the registered tools to a format required by external APIs.
 *
 * This class is primarily used to integrate tools that can be utilized programmatically
 * by a Language Model (LLM) for performing complex tasks.
 */
public class ToolRegistry {

    private final Map<String, Tool> tools = new HashMap<>();

    public void register(Tool tool) {
        tools.put(tool.getName(), tool);
        System.out.println("  [Registry] Registered tool: " + tool.getName());
    }

    /**
     * Retrieves a tool from the registry by its unique name.
     *
     * @param name The name of the tool to retrieve. It must match the name
     *             of a tool previously registered in the registry.
     * @return The {@link Tool} object corresponding to the specified name, or
     *         {@code null} if no tool with the specified name is found.
     */
    public Tool get(String name) {
        return tools.get(name);
    }

    /**
     * Converts all registered tools into a JSON array containing their metadata and input schema.
     * Each tool is represented as a JSON object with properties for the tool's name, description,
     * and input schema.
     *
     * @return A {@code JsonArray} where each element is a {@code JsonObject}
     *         representing the metadata and input schema of a registered tool.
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

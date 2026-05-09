package ch.zhaw.agent.tool;

import com.google.gson.JsonObject;

/**
 * This is the "hands" of the agent.
 * 
 * Think of it like an interface in the Strategy pattern (you know this from Racetrack):
 * every tool has a name, a description, an input schema, and an execute method.
 * The agent doesn't care HOW each tool works — it just calls execute().
 * 
 * The LLM sees the name + description + schema and decides when to use it.
 * YOU write the actual logic in execute().
 */
public interface Tool {

    /** Unique name the LLM will use to call this tool */
    String getName();

    /** 
     * Human-readable description — this is what the LLM reads to decide 
     * whether to use this tool. Make it clear and specific.
     */
    String getDescription();

    /**
     * JSON Schema describing the input parameters.
     * The LLM uses this to construct valid arguments.
     * 
     * Example:
     * {
     *   "type": "object",
     *   "properties": {
     *     "expression": { "type": "string", "description": "Math expression to evaluate" }
     *   },
     *   "required": ["expression"]
     * }
     */
    JsonObject getInputSchema();

    /**
     * Actually execute the tool with the given input.
     * Returns a string result that gets fed back to the LLM.
     * 
     * @param input The JSON input the LLM constructed
     * @return The result as a string
     */
    String execute(JsonObject input);
}

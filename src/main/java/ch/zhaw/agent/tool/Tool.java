package ch.zhaw.agent.tool;

import com.google.gson.JsonObject;

/**
 * Represents a tool that can be used by an LLM to perform a specific
 * task. Tools expose metadata such as a unique name, description, input schema, and an
 * execution method, which allows the LLM to integrate the tool into its decision-making process.
 */
public interface Tool {

    String getName();

    /**
     * Provides a description of the tool's functionality and its intended use.
     *
     * @return A string summarizing the tool's purpose and behavior.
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

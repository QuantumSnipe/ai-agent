package ch.zhaw.agent;

import ch.zhaw.agent.api.AnthropicClient;
import ch.zhaw.agent.tool.Tool;
import ch.zhaw.agent.tool.ToolRegistry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;


/**
 * The Agent class represents an interactive conversational agent that communicates
 * with an API client and utilizes tools to dynamically respond to user input.
 *
 * It maintains a conversation history, processes user inputs, and invokes tools
 * when necessary to generate a response.
 */
public class Agent {

    private final AnthropicClient client;
    private final ToolRegistry toolRegistry;
    private final String systemPrompt;
    private final JsonArray conversationHistory;

    private static final int MAX_ITERATIONS = 25;

    public Agent(AnthropicClient client, ToolRegistry toolRegistry, String systemPrompt) {
        this.client = client;
        this.toolRegistry = toolRegistry;
        this.systemPrompt = systemPrompt;
        this.conversationHistory = new JsonArray();
    }

    /**
     * Processes the given user message in the context of a conversational agent.
     * The method manages conversation history, interacts with an external API (Claude),
     * and optionally handles tool execution based on the response from Claude.
     * The response from the agent is iteratively refined until a termination
     * condition or the maximum number of iterations is reached.
     *
     * @param userMessage The message provided by the user to initiate or continue the conversation.
     * @return The agent's final response as a string, potentially after handling tools
     *         or iterations.
     * @throws Exception If an error occurs while interacting with the external API
     *         or executing tools.
     */
    public String run(String userMessage) throws Exception {
        // Step 1: Add the user's message to the conversation
        JsonObject userMsg = new JsonObject();
        userMsg.addProperty("role", "user");
        JsonArray userContent = new JsonArray();
        JsonObject textBlock = new JsonObject();
        textBlock.addProperty("type", "text");
        textBlock.addProperty("text", userMessage);
        userContent.add(textBlock);
        userMsg.add("content", userContent);
        conversationHistory.add(userMsg);

        int iterations = 0;

        while (iterations < MAX_ITERATIONS) {
            iterations++;
            System.out.println("  [Agent] Iteration " + iterations + " — calling Claude...");

            JsonObject response = client.sendMessage(
                    systemPrompt, conversationHistory, toolRegistry.toApiJson());

            String stopReason = response.get("stop_reason").getAsString();
            JsonArray contentBlocks = response.getAsJsonArray("content");

            JsonObject assistantMsg = new JsonObject();
            assistantMsg.addProperty("role", "assistant");
            assistantMsg.add("content", contentBlocks);
            conversationHistory.add(assistantMsg);

            if ("end_turn".equals(stopReason)) {
                System.out.println("  [Agent] Claude finished (end_turn)");
                return extractTextFromContent(contentBlocks);
            }

            // Use tools
            if ("tool_use".equals(stopReason)) {
                System.out.println("  [Agent] Claude wants to use tool(s)...");

                // Process ALL tool calls in this response
                // (Claude can request multiple tools in one turn)
                JsonArray toolResults = new JsonArray();

                for (var element : contentBlocks) {
                    JsonObject block = element.getAsJsonObject();
                    if ("tool_use".equals(block.get("type").getAsString())) {
                        String toolId = block.get("id").getAsString();
                        String toolName = block.get("name").getAsString();
                        JsonObject toolInput = block.getAsJsonObject("input");

                        System.out.println("  [Agent] → Calling tool: " + toolName
                                + " with input: " + toolInput);

                        // Look up and execute the tool
                        Tool tool = toolRegistry.get(toolName);
                        String result;
                        if (tool == null) {
                            result = "Error: Unknown tool '" + toolName + "'";
                        } else {
                            result = tool.execute(toolInput);
                        }

                        System.out.println("  [Agent] ← Tool result: "
                                + truncate(result, 200));

                        // Build the tool_result block
                        JsonObject toolResult = new JsonObject();
                        toolResult.addProperty("type", "tool_result");
                        toolResult.addProperty("tool_use_id", toolId);
                        toolResult.addProperty("content", result);
                        toolResults.add(toolResult);
                    }
                }

                // Step 4: Feed tool results back to Claude as a "user" message
                JsonObject toolResultMsg = new JsonObject();
                toolResultMsg.addProperty("role", "user");
                toolResultMsg.add("content", toolResults);
                conversationHistory.add(toolResultMsg);

                continue;
            }

            System.out.println("  [Agent] Unexpected stop_reason: " + stopReason);
            return extractTextFromContent(contentBlocks);
        }

        return "[Agent hit max iterations (" + MAX_ITERATIONS
                + "). The task might be too complex for a single run.]";
    }

    /**
     * Extracts and concatenates text from the given JSON array of content blocks.
     * Each content block is expected to be a JSON object, and only blocks of type "text"
     * are considered. Text from multiple blocks is joined with newline characters.
     *
     * @param contentBlocks the JSON array of content blocks containing potential text elements
     * @return a concatenated string containing all the extracted text from the provided content blocks
     */
    private String extractTextFromContent(JsonArray contentBlocks) {
        StringBuilder sb = new StringBuilder();
        for (var element : contentBlocks) {
            JsonObject block = element.getAsJsonObject();
            if ("text".equals(block.get("type").getAsString())) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(block.get("text").getAsString());
            }
        }
        return sb.toString();
    }

    /**
     * Truncates the given string to a specified maximum length and appends
     * ellipsis ("...") if the string exceeds that length.
     *
     * @param s The input string to be truncated.
     * @param maxLen The maximum length of the truncated string, including the ellipsis.
     * @return The truncated string with ellipsis appended if its length exceeds maxLen.
     *         If the input string length is less than or equal to maxLen, the original string is returned.
     */
    private String truncate(String s, int maxLen) {
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "...";
    }

    /**
     * Resets the conversation history for the agent.
     *
     * This method clears all stored entries from the conversation history,
     * effectively starting a new conversation session.
     */
    public void resetConversation() {
        conversationHistory.asList().clear();
    }
}
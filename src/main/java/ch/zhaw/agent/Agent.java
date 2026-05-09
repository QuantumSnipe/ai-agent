package ch.zhaw.agent;

import ch.zhaw.agent.api.AnthropicClient;
import ch.zhaw.agent.tool.Tool;
import ch.zhaw.agent.tool.ToolRegistry;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * ╔══════════════════════════════════════════════════════════════════╗
 * ║                     THE AGENT LOOP                              ║
 * ║                                                                  ║
 * ║  This is the beating heart of every AI agent ever built.         ║
 * ║  Everything else — RAG, chains, graphs — is just decoration      ║
 * ║  around this core loop:                                          ║
 * ║                                                                  ║
 * ║    1. User says something                                        ║
 * ║    2. LLM thinks about it (with tools available)                 ║
 * ║    3. LLM either:                                                ║
 * ║       a) Responds with text → done                               ║
 * ║       b) Requests a tool call → execute it, go to step 2         ║
 * ║    4. Repeat until the LLM says "I'm done"                      ║
 * ║                                                                  ║
 * ║  That's it. That's the whole pattern.                            ║
 * ║                                                                  ║
 * ║  Analogy: Think of it like a Bloodborne boss fight.              ║
 * ║  The Hunter (agent) has a weapon set (tools).                    ║
 * ║  Each turn, they observe → decide → act → observe result.        ║
 * ║  The fight (loop) continues until the boss is dead (task done).  ║
 * ╚══════════════════════════════════════════════════════════════════╝
 */
public class Agent {

    private final AnthropicClient client;
    private final ToolRegistry toolRegistry;
    private final String systemPrompt;
    private final JsonArray conversationHistory;

    /** Safety valve: max tool-call rounds before we force-stop */
    private static final int MAX_ITERATIONS = 25;

    public Agent(AnthropicClient client, ToolRegistry toolRegistry, String systemPrompt) {
        this.client = client;
        this.toolRegistry = toolRegistry;
        this.systemPrompt = systemPrompt;
        this.conversationHistory = new JsonArray();
    }

    /**
     * Run the agent on a user message. This is where the magic happens.
     *
     * @param userMessage What the user said
     * @return The agent's final text response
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

        // ┌─────────────────────────────────────────────────────┐
        // │              THE LOOP — this is THE thing           │
        // └─────────────────────────────────────────────────────┘
        while (iterations < MAX_ITERATIONS) {
            iterations++;
            System.out.println("  [Agent] Iteration " + iterations + " — calling Claude...");

            // Step 2: Send everything to Claude
            JsonObject response = client.sendMessage(
                    systemPrompt, conversationHistory, toolRegistry.toApiJson());

            // Step 3: Check what Claude wants to do
            String stopReason = response.get("stop_reason").getAsString();
            JsonArray contentBlocks = response.getAsJsonArray("content");

            // Add Claude's response to the conversation history
            JsonObject assistantMsg = new JsonObject();
            assistantMsg.addProperty("role", "assistant");
            assistantMsg.add("content", contentBlocks);
            conversationHistory.add(assistantMsg);

            // ──── BRANCH A: Claude is done talking ────
            if ("end_turn".equals(stopReason)) {
                System.out.println("  [Agent] Claude finished (end_turn)");
                return extractTextFromContent(contentBlocks);
            }

            // ──── BRANCH B: Claude wants to use tool(s) ────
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
                // (This is how the API works — tool results come in user turns)
                JsonObject toolResultMsg = new JsonObject();
                toolResultMsg.addProperty("role", "user");
                toolResultMsg.add("content", toolResults);
                conversationHistory.add(toolResultMsg);

                // → Back to the top of the loop! Claude will now see the tool
                //   results and decide what to do next.
                continue;
            }

            // Unexpected stop reason
            System.out.println("  [Agent] Unexpected stop_reason: " + stopReason);
            return extractTextFromContent(contentBlocks);
        }

        return "[Agent hit max iterations (" + MAX_ITERATIONS
                + "). The task might be too complex for a single run.]";
    }

    /**
     * Extract text content from Claude's response blocks.
     * Claude's response is an array of content blocks — we want the text ones.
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

    private String truncate(String s, int maxLen) {
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "...";
    }

    /** Clear conversation history (start fresh) */
    public void resetConversation() {
        conversationHistory.asList().clear();
    }
}
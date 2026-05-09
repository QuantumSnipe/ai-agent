package ch.zhaw.agent.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Raw HTTP client for the Anthropic Messages API.
 * 
 * No SDK, no magic — just HTTP POST requests with JSON bodies.
 * This is intentionally bare so you can see exactly what goes over the wire.
 * 
 * The API works like this:
 * 1. You POST to /v1/messages with your model, tools, and conversation history
 * 2. Claude responds with either:
 *    - stop_reason "end_turn" → it's done, here's the text
 *    - stop_reason "tool_use" → it wants to call a tool, here are the details
 * 3. If tool_use: you execute the tool, append the result, and POST again
 */
public class AnthropicClient {

    private static final String API_URL = "https://api.anthropic.com/v1/messages";
    private static final String API_VERSION = "2023-06-01";

    private final String apiKey;
    private final String model;
    private final HttpClient httpClient;

    public AnthropicClient(String apiKey, String model) {
        this.apiKey = apiKey;
        this.model = model;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /**
     * Send a message to Claude and get back the raw JSON response.
     *
     * @param systemPrompt The system prompt (agent personality/instructions)
     * @param messages     The conversation history (user + assistant turns)
     * @param tools        The tools array (from ToolRegistry.toApiJson())
     * @return Parsed JSON response from the API
     */
    public JsonObject sendMessage(String systemPrompt, JsonArray messages, JsonArray tools) 
            throws Exception {
        
        // Build the request body
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("max_tokens", 4096);
        body.addProperty("system", systemPrompt);
        body.add("messages", messages);

        if (tools != null && tools.size() > 0) {
            body.add("tools", tools);
        }

        String jsonBody = body.toString();

        // Build the HTTP request — this is all the API needs
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(API_URL))
                .header("Content-Type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", API_VERSION)
                .timeout(Duration.ofSeconds(120))
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();

        // Send it and parse the response
        HttpResponse<String> response = httpClient.send(request, 
                HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("API error (HTTP " + response.statusCode() + "): " 
                    + response.body());
        }

        return JsonParser.parseString(response.body()).getAsJsonObject();
    }
}

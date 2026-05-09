package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Web search tool using DuckDuckGo's HTML interface.
 * 
 * No API key needed — this scrapes DDG's lite/HTML search page.
 * In production you'd use a proper search API (Google, Bing, Tavily, etc.)
 * but this works for learning and doesn't cost anything.
 * 
 * The LLM uses this to research topics before creating presentations.
 */
public class WebSearchTool implements Tool {

    private final HttpClient httpClient;

    public WebSearchTool() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .build();
    }

    @Override
    public String getName() {
        return "web_search";
    }

    @Override
    public String getDescription() {
        return "Searches the web using DuckDuckGo and returns the top results with titles, " +
               "URLs, and snippets. Use this to research topics, find facts, gather data " +
               "for presentations, or verify information. Returns up to 10 results.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();
        JsonObject query = new JsonObject();
        query.addProperty("type", "string");
        query.addProperty("description", "The search query, e.g. 'climate change statistics 2024'");
        properties.add("query", query);

        schema.add("properties", properties);

        JsonArray required = new JsonArray();
        required.add("query");
        schema.add("required", required);

        return schema;
    }

    @Override
    public String execute(JsonObject input) {
        String query = input.get("query").getAsString();
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String url = "https://html.duckduckgo.com/html/?q=" + encoded;

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (compatible; ResearchAgent/1.0)")
                    .timeout(Duration.ofSeconds(20))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                return "Search failed (HTTP " + response.statusCode() + ")";
            }

            List<SearchResult> results = parseResults(response.body());

            if (results.isEmpty()) {
                return "No results found for: " + query;
            }

            StringBuilder sb = new StringBuilder();
            sb.append("Search results for: ").append(query).append("\n\n");
            for (int i = 0; i < results.size(); i++) {
                SearchResult r = results.get(i);
                sb.append(i + 1).append(". ").append(r.title).append("\n");
                sb.append("   URL: ").append(r.url).append("\n");
                sb.append("   ").append(r.snippet).append("\n\n");
            }
            return sb.toString();

        } catch (Exception e) {
            return "Search error: " + e.getMessage();
        }
    }

    private List<SearchResult> parseResults(String html) {
        List<SearchResult> results = new ArrayList<>();

        // Parse DuckDuckGo HTML results
        // Each result is in a <div class="result"> or similar structure
        // We extract the <a> tag (title + URL) and snippet text
        
        // Pattern for result links
        Pattern linkPattern = Pattern.compile(
                "<a[^>]+class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.+?)</a>",
                Pattern.DOTALL);
        Pattern snippetPattern = Pattern.compile(
                "<a[^>]+class=\"result__snippet\"[^>]*>(.+?)</a>",
                Pattern.DOTALL);

        // Split by result blocks
        String[] blocks = html.split("class=\"result results_links");

        for (String block : blocks) {
            Matcher linkMatcher = linkPattern.matcher(block);
            Matcher snippetMatcher = snippetPattern.matcher(block);

            if (linkMatcher.find()) {
                String url = cleanUrl(linkMatcher.group(1));
                String title = stripHtml(linkMatcher.group(2));
                String snippet = snippetMatcher.find() ? stripHtml(snippetMatcher.group(1)) : "";

                if (!title.isEmpty() && !url.isEmpty()) {
                    results.add(new SearchResult(title, url, snippet));
                }
            }

            if (results.size() >= 10) break;
        }

        return results;
    }

    private String cleanUrl(String url) {
        // DDG wraps URLs in a redirect — extract the actual URL
        if (url.contains("uddg=")) {
            int start = url.indexOf("uddg=") + 5;
            int end = url.indexOf("&", start);
            String encoded = (end > start) ? url.substring(start, end) : url.substring(start);
            try {
                return java.net.URLDecoder.decode(encoded, StandardCharsets.UTF_8);
            } catch (Exception e) {
                return url;
            }
        }
        return url;
    }

    private String stripHtml(String html) {
        return html.replaceAll("<[^>]+>", "")
                   .replaceAll("&amp;", "&")
                   .replaceAll("&lt;", "<")
                   .replaceAll("&gt;", ">")
                   .replaceAll("&quot;", "\"")
                   .replaceAll("&#x27;", "'")
                   .replaceAll("&nbsp;", " ")
                   .replaceAll("\\s+", " ")
                   .trim();
    }

    private record SearchResult(String title, String url, String snippet) {}
}

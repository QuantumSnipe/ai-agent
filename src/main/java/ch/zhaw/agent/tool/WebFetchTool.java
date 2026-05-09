package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Fetches a web page and extracts its text content.
 * 
 * After searching, the agent often needs to actually READ a page
 * to get the details. This tool fetches the HTML and strips it
 * down to readable text.
 * 
 * Think of web_search as scanning the library catalog,
 * and web_fetch as actually opening a book and reading it.
 */
public class WebFetchTool implements Tool {

    private final HttpClient httpClient;
    private static final int MAX_CHARS = 15_000;

    public WebFetchTool() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .build();
    }

    @Override
    public String getName() {
        return "web_fetch";
    }

    @Override
    public String getDescription() {
        return "Fetches a web page at the given URL and returns its text content " +
               "(HTML stripped). Use this after web_search to read the full content " +
               "of a specific page. Returns up to ~15,000 characters.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();
        JsonObject url = new JsonObject();
        url.addProperty("type", "string");
        url.addProperty("description", "The full URL to fetch, e.g. 'https://example.com/article'");
        properties.add("url", url);

        schema.add("properties", properties);

        JsonArray required = new JsonArray();
        required.add("url");
        schema.add("required", required);

        return schema;
    }

    @Override
    public String execute(JsonObject input) {
        String url = input.get("url").getAsString();
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (compatible; ResearchAgent/1.0)")
                    .header("Accept", "text/html,application/xhtml+xml")
                    .timeout(Duration.ofSeconds(20))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                return "Fetch failed (HTTP " + response.statusCode() + ") for: " + url;
            }

            String text = extractText(response.body());

            if (text.length() > MAX_CHARS) {
                text = text.substring(0, MAX_CHARS) + "\n\n... [truncated at " + MAX_CHARS + " chars]";
            }

            return "Content from " + url + ":\n\n" + text;

        } catch (Exception e) {
            return "Fetch error for " + url + ": " + e.getMessage();
        }
    }

    /**
     * Extract readable text from HTML.
     * This is a simple approach — strips tags, scripts, styles, and cleans up whitespace.
     * For production you'd use Jsoup or similar.
     */
    private String extractText(String html) {
        // Remove script and style blocks entirely
        String text = html;
        text = Pattern.compile("<script[^>]*>.*?</script>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE)
                .matcher(text).replaceAll("");
        text = Pattern.compile("<style[^>]*>.*?</style>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE)
                .matcher(text).replaceAll("");
        text = Pattern.compile("<nav[^>]*>.*?</nav>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE)
                .matcher(text).replaceAll("");
        text = Pattern.compile("<footer[^>]*>.*?</footer>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE)
                .matcher(text).replaceAll("");
        text = Pattern.compile("<!--.*?-->", Pattern.DOTALL)
                .matcher(text).replaceAll("");

        // Add newlines for block elements
        text = text.replaceAll("(?i)<br[^>]*>", "\n");
        text = text.replaceAll("(?i)</(p|div|h[1-6]|li|tr|article|section)>", "\n");
        text = text.replaceAll("(?i)<(p|div|h[1-6]|li|tr|article|section)[^>]*>", "\n");

        // Strip remaining tags
        text = text.replaceAll("<[^>]+>", "");

        // Decode common entities
        text = text.replaceAll("&amp;", "&")
                   .replaceAll("&lt;", "<")
                   .replaceAll("&gt;", ">")
                   .replaceAll("&quot;", "\"")
                   .replaceAll("&#x27;", "'")
                   .replaceAll("&#39;", "'")
                   .replaceAll("&nbsp;", " ");

        // Clean up whitespace
        text = text.replaceAll("[ \\t]+", " ");
        text = text.replaceAll("\\n\\s*\\n+", "\n\n");
        text = text.trim();

        return text;
    }
}

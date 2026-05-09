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
 * A tool for performing web searches using DuckDuckGo and extracting relevant information.
 * This tool allows users to query the web and retrieve top search results, including
 * titles, URLs, and snippet previews.
 *
 * The class interacts with a web search engine via HTTP, processes the returned
 * HTML, and structures the search results for further use. It is particularly useful
 * for research, information retrieval, and data gathering tasks.
 *
 * Implements the {@code Tool} interface to provide metadata, a query schema, and execution
 * functionality.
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

    /**
     * Parses the provided HTML string to extract a list of search results.
     * The method identifies result blocks within the HTML, extracts links, titles,
     * and snippets, and constructs a list of SearchResult records.
     *
     * @param html The HTML content from which search results are to be extracted.
     *             This is expected to contain search results formatted in
     *             a structure resembling DuckDuckGo's HTML response.
     * @return A list of SearchResult objects containing the extracted title, URL,
     *         and snippet of the search results. The list is capped at a maximum
     *         of 10 results. If no results are found, an empty list is returned.
     */
    private List<SearchResult> parseResults(String html) {
        List<SearchResult> results = new ArrayList<>();

        // Pattern for result list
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

    /**
     * Cleans and extracts the actual URL from a potentially wrapped URL.
     * Some search engines, such as DuckDuckGo, wrap URLs with redirect
     * parameters. This method identifies and decodes the actual URL
     * from such wrapped URLs.
     *
     * @param url The original URL string, which may contain redirect parameters
     *            like "uddg=" that point to the encoded actual URL.
     * @return The cleaned URL as a decoded string, or the original URL
     *         if no wrapping or decoding issue occurs.
     */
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

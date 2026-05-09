package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.net.InetAddress;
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
            URI uri = URI.create(url);

            // SSRF defense: reject non-http(s), and reject hostnames that resolve
            // to loopback / private / link-local / multicast / any-local addresses.
            String ssrfReason = ssrfRefusalReason(uri);
            if (ssrfReason != null) {
                return "Refused: " + ssrfReason + " (url=" + url + ")";
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(uri)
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
     * Returns a human‑readable refusal reason if this URI should be blocked,
     * or null if it's safe to fetch. Defends against SSRF: cloud metadata
     * (169.254.169.254), localhost services, LAN addresses, etc.
     *
     * Note: this resolves DNS once. A full defense against DNS rebinding would
     * require pinning the resolved IP for the actual connection, which Java's
     * HttpClient doesn't expose cleanly. Good enough for a research agent.
     */
    private String ssrfRefusalReason(URI uri) {
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return "only http(s) URLs are allowed";
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return "missing hostname";
        }
        try {
            InetAddress[] addrs = InetAddress.getAllByName(host);
            for (InetAddress addr : addrs) {
                if (addr.isLoopbackAddress())   return "loopback address (" + addr.getHostAddress() + ")";
                if (addr.isAnyLocalAddress())   return "wildcard address";
                if (addr.isLinkLocalAddress())  return "link-local address (" + addr.getHostAddress() + ")";
                if (addr.isSiteLocalAddress())  return "private RFC1918 address (" + addr.getHostAddress() + ")";
                if (addr.isMulticastAddress())  return "multicast address";
                String ip = addr.getHostAddress();
                // Cloud metadata services and a few ranges Java doesn't flag.
                if (ip.startsWith("169.254."))  return "link-local / cloud metadata (" + ip + ")";
                if (ip.startsWith("127."))      return "loopback range (" + ip + ")";
                if (ip.startsWith("100.64."))   return "carrier-grade NAT (" + ip + ")";
                if (ip.equals("::1") || ip.startsWith("fc") || ip.startsWith("fd"))
                                               return "IPv6 loopback / unique-local (" + ip + ")";
            }
        } catch (Exception e) {
            return "could not resolve hostname: " + e.getMessage();
        }
        return null;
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

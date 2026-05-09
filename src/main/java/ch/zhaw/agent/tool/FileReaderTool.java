package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A tool that reads file contents from the local filesystem.
 *
 * "Read‑only is safe" is a trap. A read tool combined with ANY outbound channel
 * (web fetch, search, presentation, write_file) is an exfiltration primitive.
 * Restricted in two ways:
 *   1. Path must resolve INSIDE one of the allowed roots (after symlink resolution)
 *   2. Resolved path must not match a denylist of obviously sensitive names
 */
public class FileReaderTool implements Tool {

    private static final long MAX_BYTES = 100_000;

    /** Names whose presence anywhere in the resolved path is a hard refuse. */
    private static final List<Pattern> SENSITIVE_NAMES = List.of(
            Pattern.compile("(^|/)\\.ssh(/|$)"),
            Pattern.compile("(^|/)\\.aws(/|$)"),
            Pattern.compile("(^|/)\\.gnupg(/|$)"),
            Pattern.compile("(^|/)\\.kube(/|$)"),
            Pattern.compile("(^|/)\\.env(\\..*)?$"),
            Pattern.compile("(^|/)id_rsa(\\.pub)?$"),
            Pattern.compile("(^|/)id_ed25519(\\.pub)?$"),
            Pattern.compile("(^|/)\\..*_history$"),
            Pattern.compile("(^|/)credentials(\\.json)?$"),
            Pattern.compile("/etc/(shadow|passwd|sudoers)"),
            Pattern.compile("/proc/.*/(environ|maps|mem)")
    );

    private final List<Path> allowedRoots;

    public FileReaderTool(List<Path> allowedRoots) {
        this.allowedRoots = allowedRoots.stream()
                .map(Path::toAbsolutePath)
                .map(Path::normalize)
                .toList();
    }

    @Override
    public String getName() {
        return "read_file";
    }

    @Override
    public String getDescription() {
        StringBuilder roots = new StringBuilder();
        for (Path r : allowedRoots) roots.append("\n  - ").append(r);
        return "Reads the contents of a file as text. Reads are restricted to these roots:"
                + roots
                + "\nPaths outside these roots, symlinks pointing outside, and sensitive "
                + "filenames (.env, .ssh keys, credentials, history files) are refused.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();
        JsonObject path = new JsonObject();
        path.addProperty("type", "string");
        path.addProperty("description", "Path to the file. Must be inside an allowed root.");
        properties.add("path", path);

        schema.add("properties", properties);

        JsonArray required = new JsonArray();
        required.add("path");
        schema.add("required", required);

        return schema;
    }

    @Override
    public String execute(JsonObject input) {
        String filePath = input.get("path").getAsString();
        try {
            Path requested = Path.of(filePath);
            if (!Files.exists(requested)) {
                return "Error: File not found: " + filePath;
            }

            // Resolve symlinks BEFORE checking the allowlist — otherwise a symlink
            // inside an allowed root could point at /etc/shadow.
            Path resolved = requested.toRealPath();

            if (!isInsideAllowedRoot(resolved)) {
                return "Error: Refused. Path is outside the allowed roots. "
                        + "Resolved to: " + resolved;
            }

            String resolvedStr = resolved.toString();
            for (Pattern p : SENSITIVE_NAMES) {
                if (p.matcher(resolvedStr).find()) {
                    return "Error: Refused. Path matches a sensitive-name pattern ("
                            + p.pattern() + ").";
                }
            }

            if (Files.size(resolved) > MAX_BYTES) {
                return "Error: File too large (>" + MAX_BYTES + " bytes).";
            }

            return Files.readString(resolved);
        } catch (IOException e) {
            return "Error reading file: " + e.getMessage();
        }
    }

    private boolean isInsideAllowedRoot(Path resolved) {
        for (Path root : allowedRoots) {
            if (resolved.startsWith(root)) return true;
        }
        return false;
    }
}

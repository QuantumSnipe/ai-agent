package ch.zhaw.agent.tool;

import ch.zhaw.agent.security.DockerSandbox;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * A tool that writes content to a file within a sandboxed workspace environment.
 * This tool ensures that file operations occur in an isolated container, making
 * it safe to use in restricted environments. The workspace is located at `/workspace/`,
 * and file paths should be specified relative to this root directory.
 *
 * The tool operates by taking a JSON input describing the file path and the content
 * to be written. It uses the supplied {@link DockerSandbox} instance to perform the
 * file writing operation within the sandbox.
 *
 * The tool provides the following operations:
 * - Retrieving the tool's name with {@code getName()}.
 * - Describing the operation with {@code getDescription()}.
 * - Constructing a JSON schema for input validation with {@code getInputSchema()}.
 * - Executing the file writing process using {@code execute(JsonObject input)}.
 */
public class SandboxedFileWriterTool implements Tool {

    private final DockerSandbox sandbox;

    public SandboxedFileWriterTool(DockerSandbox sandbox) {
        this.sandbox = sandbox;
    }

    @Override
    public String getName() {
        return "write_file";
    }

    @Override
    public String getDescription() {
        return "Writes content to a file in the sandboxed workspace. " +
               "The file exists only inside the sandbox. " +
               "Use paths relative to /workspace/, e.g. 'notes.txt' or 'src/Main.java'.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();

        JsonObject path = new JsonObject();
        path.addProperty("type", "string");
        path.addProperty("description", "Path inside the sandbox workspace");
        properties.add("path", path);

        JsonObject content = new JsonObject();
        content.addProperty("type", "string");
        content.addProperty("description", "Content to write");
        properties.add("content", content);

        schema.add("properties", properties);

        JsonArray required = new JsonArray();
        required.add("path");
        required.add("content");
        schema.add("required", required);

        return schema;
    }

    @Override
    public String execute(JsonObject input) {
        String path = input.get("path").getAsString();
        String content = input.get("content").getAsString();

        // Normalize path to be inside /workspace
        if (!path.startsWith("/")) {
            path = "/workspace/" + path;
        }

        try {
            String result = sandbox.writeFile(path, content);
            return result + " (" + content.length() + " chars)";
        } catch (Exception e) {
            return "Error writing file in sandbox: " + e.getMessage();
        }
    }
}

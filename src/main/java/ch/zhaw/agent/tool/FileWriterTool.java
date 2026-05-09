package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A tool that writes content to a file.
 * 
 * This gives the agent "hands" to create and modify files.
 * Combined with read_file, the agent can now inspect code and fix it.
 */
public class FileWriterTool implements Tool {

    @Override
    public String getName() {
        return "write_file";
    }

    @Override
    public String getDescription() {
        return "Writes the given content to a file at the specified path. " +
               "Creates the file if it doesn't exist, overwrites if it does. " +
               "Creates parent directories automatically.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();

        JsonObject path = new JsonObject();
        path.addProperty("type", "string");
        path.addProperty("description", "Path where the file should be written");
        properties.add("path", path);

        JsonObject content = new JsonObject();
        content.addProperty("type", "string");
        content.addProperty("description", "The content to write to the file");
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
        String filePath = input.get("path").getAsString();
        String content = input.get("content").getAsString();
        try {
            Path path = Path.of(filePath);
            // Create parent dirs if they don't exist
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, content);
            return "Successfully wrote " + content.length() + " characters to " + filePath;
        } catch (IOException e) {
            return "Error writing file: " + e.getMessage();
        }
    }
}

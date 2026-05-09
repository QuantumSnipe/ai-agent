package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A tool that reads file contents from the local filesystem.
 * 
 * This is one of the most fundamental agent tools — it gives the LLM
 * "eyes" to look at files. Without this, it's blind to your codebase.
 */
public class FileReaderTool implements Tool {

    @Override
    public String getName() {
        return "read_file";
    }

    @Override
    public String getDescription() {
        return "Reads the contents of a file at the given path and returns it as text. " +
               "Use this to inspect source code, config files, logs, or any text file.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();
        JsonObject path = new JsonObject();
        path.addProperty("type", "string");
        path.addProperty("description", "Absolute or relative path to the file to read");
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
            Path path = Path.of(filePath);
            if (!Files.exists(path)) {
                return "Error: File not found: " + filePath;
            }
            if (Files.size(path) > 100_000) {
                return "Error: File too large (>" + 100_000 + " bytes). " +
                       "Read a smaller file or use a different approach.";
            }
            return Files.readString(path);
        } catch (IOException e) {
            return "Error reading file: " + e.getMessage();
        }
    }
}

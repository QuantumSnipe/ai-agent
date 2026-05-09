package ch.zhaw.agent.tool;

import ch.zhaw.agent.security.DockerSandbox;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * A tool that allows the execution of shell commands within a sandboxed environment.
 * The environment provided by the sandbox is isolated, with no network access and no
 * access to the host filesystem. This tool can be used for purposes such as running
 * programs, retrieving information, listing files, and similar tasks.
 *
 * The sandbox includes the following tools: bash, python3, node, git, curl (no network),
 * jq, and tree. Each execution has a timeout of 30 seconds to ensure safe and bounded operation.
 */
public class SandboxedShellTool implements Tool {

    private final DockerSandbox sandbox;

    public SandboxedShellTool(DockerSandbox sandbox) {
        this.sandbox = sandbox;
    }

    @Override
    public String getName() {
        return "run_shell";
    }

    @Override
    public String getDescription() {
        return "Executes a shell command in a sandboxed environment and returns the output. " +
               "The sandbox has no network access and no access to the host filesystem. " +
               "Use this to run programs, check info, list files, etc. " +
               "Has a 30s timeout. Available tools: bash, python3, node, git, curl (no network), jq, tree.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();
        JsonObject command = new JsonObject();
        command.addProperty("type", "string");
        command.addProperty("description", "The shell command to execute");
        properties.add("command", command);

        schema.add("properties", properties);

        JsonArray required = new JsonArray();
        required.add("command");
        schema.add("required", required);

        return schema;
    }

    @Override
    public String execute(JsonObject input) {
        String command = input.get("command").getAsString();
        try {
            String result = sandbox.exec(command);
            if (result.length() > 10_000) {
                result = result.substring(0, 10_000) + "\n... [truncated]";
            }
            return result;
        } catch (Exception e) {
            return "Error executing command in sandbox: " + e.getMessage();
        }
    }
}

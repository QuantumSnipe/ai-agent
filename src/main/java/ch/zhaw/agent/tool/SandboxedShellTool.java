package ch.zhaw.agent.tool;

import ch.zhaw.agent.security.DockerSandbox;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Shell tool that runs commands INSIDE the Docker sandbox.
 * 
 * Same interface as ShellTool, but the command never touches your machine.
 * If a prompt injection tricks the agent into running "rm -rf /",
 * it only destroys the disposable container.
 * 
 * The container has:
 *   - No network access (can't exfiltrate your API key)
 *   - No access to your filesystem (can't read your files)
 *   - Limited memory and CPU (can't crypto-mine)
 *   - Limited process count (can't fork-bomb)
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

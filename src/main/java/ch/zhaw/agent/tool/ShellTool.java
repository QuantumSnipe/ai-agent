package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/**
 * ShellTool is a concrete implementation of the Tool interface that allows
 * execution of shell commands. The tool integrates with the agent to run
 * system commands and retrieves their output.
 *
 * This tool supports a variety of use cases, including running applications,
 * retrieving system information, listing files, compiling code, running tests,
 * and installing packages.
 *
 * The tool enforces a timeout of 30 seconds to prevent commands from running indefinitely.
 * Commands are executed through a shell process, with both stdout and stderr concatenated
 * into the result.
 */
public class ShellTool implements Tool {

    private static final int TIMEOUT_SECONDS = 30;

    @Override
    public String getName() {
        return "run_shell";
    }

    @Override
    public String getDescription() {
        return "Executes a shell command and returns the output (stdout + stderr). " +
               "Use this to run programs, check system info, list files, compile code, " +
               "run tests, install packages, etc. Has a " + TIMEOUT_SECONDS + "s timeout.";
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();
        JsonObject command = new JsonObject();
        command.addProperty("type", "string");
        command.addProperty("description", "The shell command to execute, e.g. 'ls -la' or 'javac Main.java'");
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
            ProcessBuilder pb = new ProcessBuilder("bash", "-c", command);
            pb.redirectErrorStream(true); // merge stderr into stdout
            Process process = pb.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "Error: Command timed out after " + TIMEOUT_SECONDS + " seconds";
            }

            int exitCode = process.exitValue();
            String result = output.toString().trim();

            if (result.length() > 10_000) {
                result = result.substring(0, 10_000) + "\n... [truncated]";
            }

            return "Exit code: " + exitCode + "\n" + result;
        } catch (Exception e) {
            return "Error executing command: " + e.getMessage();
        }
    }
}

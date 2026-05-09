package ch.zhaw.agent.security;

import ch.zhaw.agent.tool.Tool;
import com.google.gson.JsonObject;

import java.util.Scanner;
import java.util.Set;

/**
 * A decorator for tools that introduces additional safeguards, such as
 * requiring confirmation for dangerous operations and sanitizing outputs
 * from untrusted sources.
 *
 * The ToolGuard class acts as a protective wrapper around a Tool instance.
 * It ensures that dangerous tools prompt the user for manual confirmation
 * before execution and that tools producing untrusted output go through
 * an output sanitization layer. The safeguards are determined based on
 * predefined lists of "dangerous" and "untrusted output" tools.
 */
public class ToolGuard implements Tool {

    private final Tool wrapped;
    private final boolean requiresConfirmation;
    private final boolean sanitizeOutput;
    private final Scanner scanner;

    private static final Set<String> DANGEROUS_TOOLS = Set.of(
        "run_shell",            // Can execute ANYTHING on your machine
        "write_file",           // Can overwrite important files
        "create_presentation"   // Runs LLM-written JS via Node on the host
    );

    // Tools whose output comes from untrusted sources need sanitization
    private static final Set<String> UNTRUSTED_OUTPUT_TOOLS = Set.of(
        "web_search",   // Results could contain injection attempts
        "web_fetch"     // Page content is fully attacker-controlled
    );

    public ToolGuard(Tool wrapped, Scanner scanner) {
        this.wrapped = wrapped;
        this.requiresConfirmation = DANGEROUS_TOOLS.contains(wrapped.getName());
        this.sanitizeOutput = UNTRUSTED_OUTPUT_TOOLS.contains(wrapped.getName());
        this.scanner = scanner;
    }

    @Override
    public String getName() {
        return wrapped.getName();
    }

    @Override
    public String getDescription() {
        return wrapped.getDescription();
    }

    @Override
    public JsonObject getInputSchema() {
        return wrapped.getInputSchema();
    }

    @Override
    public String execute(JsonObject input) {
        // ─── Layer 2: Human confirmation for dangerous tools ───
        if (requiresConfirmation) {
            System.out.println();
            System.out.println("  ⚠ CONFIRMATION REQUIRED ⚠");
            System.out.println("  Tool:  " + wrapped.getName());
            printInputPreview(input);
            System.out.print("  Allow this? [y/n]: ");

            String answer = scanner.nextLine().trim().toLowerCase();
            if (!answer.equals("y") && !answer.equals("yes")) {
                return "Tool execution was DENIED by the user. " +
                       "Try a different approach or ask the user for guidance.";
            }
        }

        // Execute the actual tool
        String result = wrapped.execute(input);

        // ─── Layer 1: Sanitize output from untrusted sources ───
        if (sanitizeOutput) {
            if (InputSanitizer.isSuspicious(result)) {
                System.out.println("  ⚠ WARNING: Suspicious content detected in " 
                        + wrapped.getName() + " output — sanitizing");
            }
            return InputSanitizer.wrapToolOutput(wrapped.getName(), result);
        }

        return result;
    }

    /**
     * Prints a preview of the given JSON object's key-value pairs.
     * For values exceeding 400 characters, a truncated preview is displayed with the first and last 200 characters.
     *
     * @param input the JSON object containing key-value pairs to be previewed
     */
    private void printInputPreview(JsonObject input) {
        for (var entry : input.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue().isJsonPrimitive()
                    ? entry.getValue().getAsString()
                    : entry.getValue().toString();
            if (value.length() > 400) {
                System.out.println("  " + key + " (" + value.length() + " chars):");
                System.out.println("    ┌── first 200 ──");
                System.out.println("    " + value.substring(0, 200).replace("\n", "\n    "));
                System.out.println("    ├── last 200 ──");
                System.out.println("    " + value.substring(value.length() - 200).replace("\n", "\n    "));
                System.out.println("    └──────────────");
            } else {
                System.out.println("  " + key + ": " + value);
            }
        }
    }
}

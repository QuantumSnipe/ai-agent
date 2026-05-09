package ch.zhaw.agent.security;

import ch.zhaw.agent.tool.Tool;
import com.google.gson.JsonObject;

import java.util.Scanner;
import java.util.Set;

/**
 * Wraps a Tool with security checks.
 * 
 * This implements the DECORATOR pattern (you'll probably see this in PM2):
 * it wraps an existing Tool, adding behavior before/after execution
 * without modifying the original tool.
 * 
 * Three security layers:
 * 
 * 1. SANITIZATION: Clean the tool's output before it goes back to the LLM
 *    (prevents the LLM from being tricked by malicious web content)
 * 
 * 2. CONFIRMATION: For dangerous tools (shell, file write), ask the human
 *    before executing. The agent proposes, the human approves.
 *    This is like sudo — you CAN do dangerous things, but you have to
 *    explicitly say "yes, I know what I'm doing."
 * 
 * 3. RESTRICTION: Some tools can be completely blocked in certain contexts
 *    (e.g., no shell commands when processing untrusted web data)
 */
public class ToolGuard implements Tool {

    private final Tool wrapped;
    private final boolean requiresConfirmation;
    private final boolean sanitizeOutput;
    private final Scanner scanner;

    // Tools that can cause real damage need human approval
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
     * Pretty-print tool input for the confirmation prompt. Long string fields
     * (like a presentation script or shell heredoc) get a head/tail preview
     * with a length tag, so you can see what's about to run without drowning.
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

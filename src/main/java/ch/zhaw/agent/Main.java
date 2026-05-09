package ch.zhaw.agent;

import ch.zhaw.agent.api.AnthropicClient;
import ch.zhaw.agent.security.DockerSandbox;
import ch.zhaw.agent.security.ToolGuard;
import ch.zhaw.agent.tool.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;

/**
 * Research & Presentation Agent with Docker Sandbox
 * Two modes:
 *   java Main → runs with ToolGuard (confirmation prompts)
 *   java Main --sandbox → runs dangerous tools inside Docker (recommended)
 * The sandbox gives you:
 *   - No network access (can't exfiltrate your API key)
 *   - No host filesystem access (can't read your files)
 *   - Memory + CPU limits (can't mine crypto)
 *   - Process limits (can't fork-bomb)
 *   - Disposable environment (nuke it anytime)
 */
public class Main {

    private static final String SYSTEM_PROMPT = """
            You are a Research & Presentation Agent. Your job is to research topics\s
            using the web and create polished PowerPoint presentations from your findings.
           \s
            WORKFLOW for presentation requests:
            1. RESEARCH: Use web_search to find key information about the topic.
               Search multiple times with different queries to get comprehensive coverage.
            2. DEEP DIVE: Use web_fetch to read the most relevant pages in full.
               Extract specific facts, statistics, and quotes.
            3. OUTLINE: Plan the presentation structure (don't skip this step).
               A good deck usually has:
               - Title slide
               - Agenda/Overview slide
               - 3-6 content slides (one key idea per slide)
               - Summary/Conclusion slide
            4. CREATE: Use create_presentation to build the .pptx file.
               Make it visually appealing — use colors, varied layouts, shapes.
           \s
            DESIGN PRINCIPLES for presentations:
            - Pick a bold color palette that fits the topic (don't default to boring blue)
            - Use dark backgrounds for title/conclusion, lighter for content
            - Every slide needs a visual element — don't make text-only slides
            - Vary layouts: two-column, icon rows, big stat callouts, charts
            - Font pairing: use Georgia or Arial Black for titles, Calibri for body
            - Title: 36-44pt, Body: 14-16pt, Captions: 10-12pt
            - Leave breathing room — 0.5" margins minimum
            - NEVER use "#" prefix on hex colors
            - NEVER use unicode bullets — use { bullet: true } instead
           \s
            For non-presentation tasks, you can also:
            - Search the web for any information
            - Read and write files
            - Run shell commands
            - Do calculations
           \s
            Be thorough in research, creative in design, and direct in communication.
           \s""";

    public static void main(String[] args) {
        boolean useSandbox = false;
        for (String arg : args) {
            if ("--sandbox".equals(arg)) useSandbox = true;
        }

        System.out.println("╔══════════════════════════════════════════════════╗");
        System.out.println("║    RESEARCH & PRESENTATION AGENT — Java Edition  ║");
        if (useSandbox) {
            System.out.println("║    Mode: DOCKER SANDBOX (secure)                 ║");
        } else {
            System.out.println("║    Mode: GUARDED (confirmation prompts)          ║");
        }
        System.out.println("╚══════════════════════════════════════════════════╝");
        System.out.println();

        // ─── API Key ───
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("ERROR: Set ANTHROPIC_API_KEY environment variable first.");
            System.err.println("  export ANTHROPIC_API_KEY=\"sk-ant-api03-...\"");
            System.exit(1);
        }

        // ─── Client ───
        AnthropicClient client = new AnthropicClient(apiKey, "claude-sonnet-4-20250514");
        System.out.println("[*] API client ready");

        Scanner scanner = new Scanner(System.in);
        Path outputDir = Path.of(System.getProperty("user.home"), "presentations");
        DockerSandbox sandbox = null;

        // ─── Register tools based on mode ───
        ToolRegistry registry = new ToolRegistry();

        if (useSandbox) {
            // ──── SANDBOX MODE ────
            // Dangerous tools run inside Docker. Web tools are still sanitized.
            try {
                sandbox = new DockerSandbox(outputDir);
                sandbox.start();
            } catch (Exception e) {
                System.err.println("ERROR: Failed to start Docker sandbox.");
                System.err.println("  Is Docker installed and running?");
                System.err.println("  " + e.getMessage());
                System.err.println();
                System.err.println("  Install Docker: https://docs.docker.com/get-docker/");
                System.err.println("  Or run without --sandbox for guarded mode.");
                System.exit(1);
            }

            // Research tools — output sanitized (prompt injection defense)
            registry.register(new ToolGuard(new WebSearchTool(), scanner));
            registry.register(new ToolGuard(new WebFetchTool(), scanner));

            // Creation tools — run inside sandbox
            registry.register(new SandboxedPresentationTool(sandbox, outputDir));
            registry.register(new SandboxedFileWriterTool(sandbox));

            // Utility tools — shell runs inside sandbox, calc/read are safe
            registry.register(new SandboxedShellTool(sandbox));

        } else {
            // ──── GUARDED MODE ────
            // Dangerous tools need human confirmation. Web tools are sanitized.
            registry.register(new ToolGuard(new WebSearchTool(), scanner));
            registry.register(new ToolGuard(new WebFetchTool(), scanner));
            registry.register(new ToolGuard(new CreatePresentationTool(), scanner));
            registry.register(new ToolGuard(new FileWriterTool(), scanner));
            registry.register(new ToolGuard(new ShellTool(), scanner));
        }

        // read_file is restricted to specific roots. Default: project dir only.
        // Add personal roots via the AGENT_READ_ROOTS env var (colon-separated),
        // e.g. AGENT_READ_ROOTS="$HOME/notes:$HOME/research". This keeps machine-
        // specific paths out of the public source tree.
        registry.register(new FileReaderTool(resolveReadRoots()));
        registry.register(new CalculatorTool());

        System.out.println("[*] " + registry.size() + " tools registered");

        // ─── Create agent ───
        Agent agent = new Agent(client, registry, SYSTEM_PROMPT);
        System.out.println("[*] Agent ready!");
        System.out.println();
        System.out.println("  Try:");
        System.out.println("  → 'Research AI in healthcare and create a 6-slide presentation'");
        System.out.println("  → 'Make a presentation about the history of cryptography'");
        System.out.println();
        System.out.println("  Commands: 'quit' to exit, 'reset' to clear history");
        System.out.println();

        // ─── REPL ───
        final DockerSandbox sandboxRef = sandbox; // for the shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (sandboxRef != null) sandboxRef.destroy();
        }));

        while (true) {
            System.out.print("You > ");
            String input = scanner.nextLine().trim();

            if (input.equalsIgnoreCase("quit") || input.equalsIgnoreCase("exit")) {
                if (sandbox != null) sandbox.destroy();
                System.out.println("Bye!");
                break;
            }
            if (input.equalsIgnoreCase("reset")) {
                agent.resetConversation();
                System.out.println("[*] Conversation reset.");
                continue;
            }
            if (input.isEmpty()) continue;

            try {
                long start = System.currentTimeMillis();
                String response = agent.run(input);
                long elapsed = System.currentTimeMillis() - start;

                System.out.println();
                System.out.println("Agent > " + response);
                System.out.println();
                System.out.printf("  [took %.1fs]%n%n", elapsed / 1000.0);
            } catch (Exception e) {
                System.err.println("Error: " + e.getMessage());
                e.printStackTrace();
            }
        }
        scanner.close();
    }

    /**
     * Build the read_file allowlist. Always includes the project directory.
     * Users can add more roots via the AGENT_READ_ROOTS env var (colon-separated,
     * like $PATH). Empty entries and "~" are tolerated. Roots that don't exist
     * are still added — they just won't match anything.
     */
    private static List<Path> resolveReadRoots() {
        List<Path> roots = new java.util.ArrayList<>();
        roots.add(Path.of(System.getProperty("user.dir")));

        String extra = System.getenv("AGENT_READ_ROOTS");
        if (extra == null || extra.isBlank()) return List.copyOf(roots);

        String home = System.getProperty("user.home");
        for (String entry : extra.split(":")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.equals("~"))         trimmed = home;
            else if (trimmed.startsWith("~/")) trimmed = home + trimmed.substring(1);
            roots.add(Path.of(trimmed));
        }
        return List.copyOf(roots);
    }
}

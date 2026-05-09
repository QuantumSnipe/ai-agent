package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * The CreatePresentationTool class provides functionality to create PowerPoint (.pptx) presentations
 * using a user-specified PptxGenJS script. It implements the Tool interface, allowing integration
 * with other tools in a standardized manner.
 *
 * Key Points:
 * - The tool generates a PowerPoint presentation by executing a PptxGenJS JavaScript code snippet
 *   provided by the user.
 * - The JavaScript snippet operates on a pre-created `pres` object (an instance of PptxGenJS) to
 *   define the content and layout of the presentation slides.
 * - The output file is automatically saved in the user's home directory under the "presentations" folder.
 * - The tool handles script execution via Node.js and ensures that required dependencies
 *   (e.g., PptxGenJS) are available.
 *
 * Functional Overview:
 * - The `getName` method provides the name identifier for this tool ("create_presentation").
 * - The `getDescription` method returns a detailed description of the tool's functionality,
 *   including a quick reference guide for using PptxGenJS APIs, rules for writing the script,
 *   and guidelines for creating visually appealing presentations.
 * - The `getInputSchema` method returns the expected JSON schema for user input, detailing the required
 *   properties (e.g., output filename and JavaScript script).
 * - The `execute` method performs the main functionality of generating the PowerPoint presentation,
 *   including validating inputs, preparing the execution environment, and running the Node.js script
 *   to generate the presentation.
 *
 * Input Schema:
 * - The input JSON requires two fields:
 *   1. `filename`: A string representing the output filename (e.g., 'MyPresentation.pptx').
 *   2. `script`: A string containing the user-defined JavaScript code for building slides using PptxGenJS.
 *
 * Implementation Notes:
 * - The user's JavaScript code snippet is injected into a predefined Node.js script template that
 *   handles presentation creation and output file saving.
 * - The output PowerPoint file's path is sanitized and unified to ensure compatibility across
 *   different operating systems (e.g., Windows vs. Unix-based platforms).
 * - Temporary files used for script execution are cleaned up after the process concludes to
 *   prevent clutter in the output directory.
 *
 * Dependencies:
 * - Node.js: Ensure Node.js is installed and available on the system path.
 * - PptxGenJS: The tool depends on the PptxGenJS library for PowerPoint presentation*/
public class CreatePresentationTool implements Tool {

    private static final String OUTPUT_DIR = System.getProperty("user.home") + "/presentations";

    @Override
    public String getName() {
        return "create_presentation";
    }

    @Override
    public String getDescription() {
        return """
            Creates a PowerPoint (.pptx) presentation by running a PptxGenJS script.
            
            You provide the full JavaScript code that uses PptxGenJS to build slides.
            The variable `pres` (a PptxGenJS instance) is pre-created for you.
            The file will be saved automatically — just build the slides.
            
            QUICK API REFERENCE:
            - pres.layout = 'LAYOUT_16x9';  // 10" x 5.625"
            - let slide = pres.addSlide();
            - slide.background = { color: "1E2761" };
            - slide.addText("Title", { x: 0.5, y: 0.5, w: 9, h: 1, fontSize: 36, color: "FFFFFF", bold: true, fontFace: "Georgia" });
            - slide.addText([
                { text: "Bold ", options: { bold: true, breakLine: true } },
                { text: "Normal" }
              ], { x: 0.5, y: 2, w: 9, h: 2 });
            - slide.addShape(pres.shapes.RECTANGLE, { x: 0, y: 0, w: 10, h: 5.625, fill: { color: "1E2761" } });
            - slide.addShape(pres.shapes.ROUNDED_RECTANGLE, { x: 1, y: 1, w: 3, h: 2, fill: { color: "FFFFFF" }, rectRadius: 0.1 });
            - slide.addChart(pres.charts.BAR, [{ name: "Sales", labels: ["Q1","Q2"], values: [100,200] }], { x: 1, y: 1, w: 8, h: 4 });
            - Bullets: { text: "Item", options: { bullet: true, breakLine: true } }
            
            RULES:
            - NEVER use "#" prefix on colors (use "FF0000" not "#FF0000")
            - NEVER use unicode bullets like "•" (use bullet: true)
            - Use breakLine: true between text array items
            - Don't reuse option objects — create fresh ones each time
            - Make it visually appealing: use color, shapes, varied layouts
            """;
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();

        JsonObject filename = new JsonObject();
        filename.addProperty("type", "string");
        filename.addProperty("description", "Output filename (without path), e.g. 'AI_Research_2024.pptx'");
        properties.add("filename", filename);

        JsonObject script = new JsonObject();
        script.addProperty("type", "string");
        script.addProperty("description", 
            "PptxGenJS JavaScript code to build the slides. " +
            "The `pres` variable is already created. Just add slides and content. " +
            "Do NOT call pres.writeFile() — that's handled automatically.");
        properties.add("script", script);

        schema.add("properties", properties);

        JsonArray required = new JsonArray();
        required.add("filename");
        required.add("script");
        schema.add("required", required);

        return schema;
    }

    @Override
    public String execute(JsonObject input) {
        String filename = input.get("filename").getAsString();
        String userScript = input.get("script").getAsString();

        if (!filename.endsWith(".pptx")) {
            filename += ".pptx";
        }

        try {
            // Ensure output directory exists
            Path outputDir = Path.of(OUTPUT_DIR);
            Files.createDirectories(outputDir);
            Path outputPath = outputDir.resolve(filename);

            // Ensure pptxgenjs is available
            ensurePptxGenJs();

            // Build the complete Node.js script
            String fullScript = buildScript(userScript, outputPath.toString());

            // Write it to a temp file
            Path scriptFile = outputDir.resolve("_gen_pptx.js");
            Files.writeString(scriptFile, fullScript);

            // Execute with Node.js
            ProcessBuilder pb = new ProcessBuilder("node", scriptFile.toString());
            pb.redirectErrorStream(true);
            Process process = pb.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            boolean finished = process.waitFor(60, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "Error: Script timed out after 60 seconds";
            }

            int exitCode = process.exitValue();
            // Clean up temp script
            Files.deleteIfExists(scriptFile);

            if (exitCode != 0) {
                return "Error creating presentation (exit " + exitCode + "):\n" + output;
            }

            if (Files.exists(outputPath)) {
                long size = Files.size(outputPath);
                return "Presentation created successfully!\n" +
                       "  File: " + outputPath + "\n" +
                       "  Size: " + (size / 1024) + " KB\n" +
                       output.toString().trim();
            } else {
                return "Script ran but no file was created. Output:\n" + output;
            }

        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    private String buildScript(String userScript, String outputPath) {
        // Escape backslashes in path for Windows compatibility
        String safePath = outputPath.replace("\\", "/");

        return """
                const pptxgen = require("pptxgenjs");
                
                async function main() {
                    let pres = new pptxgen();
                    pres.layout = "LAYOUT_16x9";
                    
                    // ─── User's slide-building code ───
                    %s
                    // ─── End user code ───
                    
                    await pres.writeFile({ fileName: "%s" });
                    console.log("Presentation saved to: %s");
                }
                
                main().catch(err => {
                    console.error("Error:", err.message);
                    process.exit(1);
                });
                """.formatted(userScript, safePath, safePath);
    }

    /**
     * Ensures that the `pptxgenjs` package is available for creating PowerPoint presentations.
     *
     * This method first checks if the `pptxgenjs` library is installed globally in the system
     * using Node.js. If it is not found, the method attempts to install it globally
     * using the npm package manager.
     *
     * If the installation fails, an exception is thrown detailing the output from the installation
     * process.
     *
     * @throws Exception If the `pptxgenjs` package is not available and cannot be installed successfully.
     */
    private void ensurePptxGenJs() throws Exception {
        // Check if pptxgenjs is available
        ProcessBuilder check = new ProcessBuilder("node", "-e", "require('pptxgenjs')");
        check.redirectErrorStream(true);
        Process p = check.start();
        p.waitFor(10, TimeUnit.SECONDS);

        if (p.exitValue() != 0) {
            // Try to install it
            System.out.println("  [PresentationTool] Installing pptxgenjs...");
            ProcessBuilder install = new ProcessBuilder("npm", "install", "-g", "pptxgenjs");
            install.redirectErrorStream(true);
            Process installProc = install.start();

            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(installProc.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) out.append(line).append("\n");
            }
            installProc.waitFor(60, TimeUnit.SECONDS);

            if (installProc.exitValue() != 0) {
                throw new RuntimeException("Failed to install pptxgenjs: " + out);
            }
        }
    }
}

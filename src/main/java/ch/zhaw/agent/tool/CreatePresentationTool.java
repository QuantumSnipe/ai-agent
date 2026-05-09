package ch.zhaw.agent.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Creates PowerPoint presentations using PptxGenJS (Node.js).
 * 
 * The LLM writes a PptxGenJS script describing the slides it wants,
 * and this tool executes it to produce a .pptx file.
 * 
 * This is the "creative output" tool — after the agent gathers research
 * with web_search/web_fetch, it uses this to build the actual deck.
 * 
 * Requires: npm install -g pptxgenjs
 * (the tool will try to install it if missing)
 */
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

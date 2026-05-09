package ch.zhaw.agent.tool;

import ch.zhaw.agent.security.DockerSandbox;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.file.Path;

/**
 * Creates presentations INSIDE the Docker sandbox, then copies the
 * resulting .pptx file to the shared output directory on the host.
 * 
 * Flow:
 * 1. LLM writes PptxGenJS code
 * 2. We write the script into the container
 * 3. Node.js runs it inside the container
 * 4. The .pptx is written to /out/ (shared volume with host)
 * 5. You get the file on your machine at ~/presentations/
 * 
 * Even if the PptxGenJS code is malicious (e.g., tries to read /etc/passwd),
 * it's contained inside the sandbox with no network and no host access.
 */
public class SandboxedPresentationTool implements Tool {

    private final DockerSandbox sandbox;
    private final Path hostOutputDir;

    public SandboxedPresentationTool(DockerSandbox sandbox, Path hostOutputDir) {
        this.sandbox = sandbox;
        this.hostOutputDir = hostOutputDir;
    }

    @Override
    public String getName() {
        return "create_presentation";
    }

    @Override
    public String getDescription() {
        return """
            Creates a PowerPoint (.pptx) presentation by running a PptxGenJS script
            in a sandboxed environment. The file is saved to your ~/presentations/ folder.
            
            You provide the JavaScript code that uses PptxGenJS to build slides.
            The variable `pres` (a PptxGenJS instance) is pre-created for you.
            The file will be saved automatically — just build the slides.
            
            QUICK API REFERENCE:
            - pres.layout = 'LAYOUT_16x9';
            - let slide = pres.addSlide();
            - slide.background = { color: "1E2761" };
            - slide.addText("Title", { x: 0.5, y: 0.5, w: 9, h: 1, fontSize: 36, color: "FFFFFF", bold: true, fontFace: "Georgia" });
            - slide.addShape(pres.shapes.RECTANGLE, { x: 0, y: 0, w: 10, h: 5.625, fill: { color: "1E2761" } });
            - slide.addChart(pres.charts.BAR, [{ name: "Sales", labels: ["Q1","Q2"], values: [100,200] }], { x: 1, y: 1, w: 8, h: 4 });
            - Bullets: { text: "Item", options: { bullet: true, breakLine: true } }
            
            RULES:
            - NEVER use "#" prefix on colors (use "FF0000" not "#FF0000")
            - NEVER use unicode bullets like "•" (use bullet: true)
            - Use breakLine: true between text array items
            """;
    }

    @Override
    public JsonObject getInputSchema() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");

        JsonObject properties = new JsonObject();

        JsonObject filename = new JsonObject();
        filename.addProperty("type", "string");
        filename.addProperty("description", "Output filename, e.g. 'AI_Research.pptx'");
        properties.add("filename", filename);

        JsonObject script = new JsonObject();
        script.addProperty("type", "string");
        script.addProperty("description",
            "PptxGenJS JavaScript code. The `pres` variable is pre-created. " +
            "Just add slides. Do NOT call pres.writeFile().");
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

        // Sanitize filename (no path traversal)
        filename = filename.replaceAll("[^a-zA-Z0-9._-]", "_");

        try {
            // Build the full Node.js script
            // Output goes to /out/ which is the shared volume
            String fullScript = buildScript(userScript, "/out/" + filename);

            // Write the script into the container
            sandbox.writeFile("/workspace/_gen_pptx.js", fullScript);

            // Execute it inside the sandbox
            String result = sandbox.exec("cd /workspace && node _gen_pptx.js 2>&1");

            // Check if the file appeared on the host
            Path hostFile = hostOutputDir.resolve(filename);
            if (java.nio.file.Files.exists(hostFile)) {
                long size = java.nio.file.Files.size(hostFile);
                return "Presentation created successfully!\n" +
                       "  File: " + hostFile.toAbsolutePath() + "\n" +
                       "  Size: " + (size / 1024) + " KB\n" +
                       (result.isEmpty() ? "" : "  Log: " + result);
            } else {
                return "Script ran but file not found on host. Container output:\n" + result;
            }

        } catch (Exception e) {
            return "Error creating presentation: " + e.getMessage();
        }
    }

    private String buildScript(String userScript, String outputPath) {
        return """
                const pptxgen = require("pptxgenjs");
                
                async function main() {
                    let pres = new pptxgen();
                    pres.layout = "LAYOUT_16x9";
                    
                    // ─── User's slide-building code ───
                    %s
                    // ─── End user code ───
                    
                    await pres.writeFile({ fileName: "%s" });
                    console.log("Saved: %s");
                }
                
                main().catch(err => {
                    console.error("Error:", err.message);
                    process.exit(1);
                });
                """.formatted(userScript, outputPath, outputPath);
    }
}

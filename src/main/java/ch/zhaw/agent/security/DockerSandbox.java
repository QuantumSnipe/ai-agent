package ch.zhaw.agent.security;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Manages a Docker container that acts as a sandbox for dangerous operations.
 *
 * ╔══════════════════════════════════════════════════════════════╗
 * ║  YOUR MACHINE (host)          │  DOCKER CONTAINER (sandbox) ║
 * ║                                │                             ║
 * ║  Agent.java (the brain)       │  Shell commands run HERE     ║
 * ║  AnthropicClient (API calls)  │  File writes happen HERE     ║
 * ║  Your files, keys, etc.       │  Presentations created HERE  ║
 * ║                                │                             ║
 * ║  SAFE ✓                       │  DISPOSABLE ✓               ║
 * ╚══════════════════════════════════════════════════════════════╝
 * The sandbox:
 * - Has NO access to your filesystem (except a shared output folder)
 * - Has NO network access (can't exfiltrate data)
 * - Runs as non-root (can't escape the container easily)
 * - Is destroyed and recreated between sessions
 * Analogy: It's like a clean room in a biolab. You put the dangerous
 * stuff inside, work on it through gloves, and if something goes wrong,
 * you seal it off and burn it. Your actual lab stays clean.
 */
public class DockerSandbox {

    private static final String IMAGE_NAME = "agent-sandbox";
    private static final String CONTAINER_NAME = "agent-sandbox-instance";
    private static final int COMMAND_TIMEOUT_SECONDS = 30;

    private final Path outputDir;    // shared volume: container → host (for presentations)
    private boolean running = false;

    public DockerSandbox(Path outputDir) {
        this.outputDir = outputDir;
    }

    /**
     * Build the Docker image and start a fresh container.
     * Call this once at agent startup.
     */
    public void start() throws Exception {
        // Ensure output directory exists on host
        Files.createDirectories(outputDir);

        // Kill any leftover container from a previous run
        runHostCommand("docker rm -f " + CONTAINER_NAME, 10, true);

        // Build the image (if Dockerfile changed, this rebuilds)
        Path dockerfilePath = findDockerfile();
        System.out.println("  [Sandbox] Building Docker image...");
        String buildResult = runHostCommand(
                "docker build -t " + IMAGE_NAME + " " + dockerfilePath.getParent(),
                120, false);
        System.out.println("  [Sandbox] Image built.");

        // Start the container with:
        //   --network none     → NO internet access
        //   --read-only        → root FS is immutable
        //   --tmpfs /tmp       → writable /tmp (some tools need it)
        //   -v outputDir:/out  → shared folder for getting files OUT
        //   --memory 512m      → cap memory usage
        //   --cpus 1.0         → cap CPU usage
        //   --pids-limit 100   → prevent fork bombs
        //   --cap-drop=ALL                    no Linux capabilities
        //   --security-opt=no-new-privileges  child processes can't gain privs
        String runCmd = String.format(
                "docker run -d " +
                "--name %s " +
                "--network none " +
                "--read-only " +
                "--cap-drop=ALL " +
                "--security-opt=no-new-privileges " +
                "--tmpfs /tmp:size=100m " +
                "--tmpfs /workspace:size=500m " +
                "-v %s:/out " +
                "--memory 512m " +
                "--cpus 1.0 " +
                "--pids-limit 100 " +
                "%s",
                CONTAINER_NAME,
                outputDir.toAbsolutePath(),
                IMAGE_NAME
        );

        runHostCommand(runCmd, 15, false);
        running = true;
        System.out.println("  [Sandbox] Container started (no network, memory-limited)");
    }

    /**
     * Execute a command INSIDE the sandbox.
     * This is what ShellTool calls instead of running on the host.
     * 
     * @param command The shell command to run
     * @return stdout + stderr from the container
     */
    public String exec(String command) throws Exception {
        if (!running) {
            throw new IllegalStateException("Sandbox not started. Call start() first.");
        }

        // docker exec runs the command inside the existing container
        String execCmd = String.format(
                "docker exec %s bash -c %s",
                CONTAINER_NAME,
                escapeForShell(command)
        );

        return runHostCommand(execCmd, COMMAND_TIMEOUT_SECONDS, false);
    }

    /**
     * Write a file into the sandbox.
     * Used by FileWriterTool to put content in the container.
     */
    public String writeFile(String path, String content) throws Exception {
        if (!running) {
            throw new IllegalStateException("Sandbox not started.");
        }

        // Write content to a temp file on host, then docker cp it in
        Path tempFile = Files.createTempFile("agent-sandbox-", ".tmp");
        Files.writeString(tempFile, content);

        String cpCmd = String.format("docker cp %s %s:%s",
                tempFile.toAbsolutePath(), CONTAINER_NAME, path);
        runHostCommand(cpCmd, 10, false);

        // Fix ownership inside container
        String chownCmd = String.format("docker exec %s chown agent:agent %s",
                CONTAINER_NAME, path);
        runHostCommand(chownCmd, 5, true);

        Files.deleteIfExists(tempFile);
        return "Written to sandbox: " + path;
    }

    /**
     * Read a file from inside the sandbox.
     */
    public String readFile(String path) throws Exception {
        if (!running) {
            throw new IllegalStateException("Sandbox not started.");
        }
        return exec("cat " + path);
    }

    /**
     * Copy a file FROM the sandbox to the shared output directory.
     * Used after creating presentations to make them available on the host.
     */
    public String copyToOutput(String containerPath, String filename) throws Exception {
        if (!running) {
            throw new IllegalStateException("Sandbox not started.");
        }

        // Copy from container /workspace to /out (which is the shared volume)
        exec("cp " + containerPath + " /out/" + filename);
        
        Path hostFile = outputDir.resolve(filename);
        if (Files.exists(hostFile)) {
            return "File copied to host: " + hostFile.toAbsolutePath();
        }
        return "Warning: copy command ran but file not found on host at " + hostFile;
    }

    /**
     * Destroy the container. Call this when the agent shuts down.
     * Everything inside is lost
     */
    public void destroy() {
        try {
            runHostCommand("docker rm -f " + CONTAINER_NAME, 10, true);
            running = false;
            System.out.println("  [Sandbox] Container destroyed.");
        } catch (Exception e) {
            System.err.println("  [Sandbox] Warning: failed to destroy container: " + e.getMessage());
        }
    }

    public boolean isRunning() {
        return running;
    }

    // ─── Internal helpers ───

    private String runHostCommand(String command, int timeoutSeconds, boolean ignoreErrors) 
            throws Exception {
        ProcessBuilder pb = new ProcessBuilder("bash", "-c", command);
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

        boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Command timed out: " + command);
        }

        if (process.exitValue() != 0 && !ignoreErrors) {
            throw new RuntimeException("Command failed (exit " + process.exitValue() + "): " 
                    + output.toString().trim());
        }

        return output.toString().trim();
    }

    private String escapeForShell(String command) {
        // Wrap in single quotes, escaping any single quotes inside
        return "'" + command.replace("'", "'\\''") + "'";
    }

    private Path findDockerfile() {
        // Look for Dockerfile relative to working directory
        Path[] candidates = {
            Path.of("sandbox/Dockerfile"),
            Path.of("sandbox"),
            Path.of("."),
        };
        for (Path p : candidates) {
            Path dockerfile = p.resolve("Dockerfile");
            if (!Files.isDirectory(p)) {
                dockerfile = p;
            }
            if (Files.exists(dockerfile) || Files.exists(p.resolve("Dockerfile"))) {
                return Files.isDirectory(p) ? p : p.getParent();
            }
        }
        // Default: assume sandbox/ dir exists next to the jar
        return Path.of("sandbox");
    }
}

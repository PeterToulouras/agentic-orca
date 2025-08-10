package orca.claude;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.google.gson.*;

import java.io.*;
import java.util.*;

public class ClaudeCodeFacade {

    private static final Logger logger = LoggerFactory.getLogger(ClaudeCodeFacade.class);
    private final String claudeCliPath;
    private final Set<String> loggedSystemInfo = new HashSet<>();

    public ClaudeCodeFacade(String claudeCliPath) {
        this.claudeCliPath = claudeCliPath;
        logger.info("ClaudeCodeFacade initialized with CLI path: {}", claudeCliPath);
    }

    public String sendCodeRequest(String prompt, String sessionId) throws IOException, InterruptedException, ClaudeThrottledException {
        logger.info("Sending request to Claude CLI with sessionId: {}", sessionId);

        if (sessionId != null && !sessionId.isEmpty() && !isValidUUID(sessionId)) {
            throw new IllegalArgumentException("Invalid session ID: must be a valid UUID");
        }

        // Escape single quotes safely for bash inside script -c
        String safePrompt = prompt.replace("'", "'\"'\"'");

        StringBuilder claudeCmd = new StringBuilder();
        claudeCmd.append(claudeCliPath)
                .append(" -p --dangerously-skip-permissions --verbose --output-format stream-json");
        if (sessionId != null && !sessionId.isEmpty()) {
            claudeCmd.append(" --session-id ").append(sessionId);
        }
        claudeCmd.append(" '").append(safePrompt).append("'");

        // Wrap the command with 'script' to force a PTY for real-time output
        List<String> command = new ArrayList<>();
        command.add("script");
        command.add("-q");            // quiet mode, no start/end messages
        command.add("-c");            // execute command mode
        command.add(claudeCmd.toString());
        command.add("/dev/null");    // discard the typescript file

        logger.debug("Executing command via script: {}", String.join(" ", command));

        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(true);
        
        // Set working directory to mindmatch project
        File workingDir = new File("/workspace/mindmatch");
        processBuilder.directory(workingDir);
        logger.debug("Setting Claude CLI working directory to: {}", workingDir.getAbsolutePath());
        
        Map<String, String> env = processBuilder.environment();
        env.put("PYTHONUNBUFFERED", "1");
        env.put("TERM", "dumb"); // minimal terminal to avoid fancy output

        Process process = processBuilder.start();
        long startTime = System.currentTimeMillis();

        StringBuilder fullOutput = new StringBuilder();

        Thread outputThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    long elapsed = System.currentTimeMillis() - startTime;
                    String formatted = parseAndFormatClaudeOutput(line, elapsed);
                    logger.info("{}", formatted);
                    logger.info("Raw: {}", line);
                    synchronized (fullOutput) {
                        fullOutput.append(line).append(System.lineSeparator());
                    }
                }
            } catch (IOException e) {
                logger.error("Error reading Claude CLI output", e);
            }
        }, "ClaudeOutputReader");

        outputThread.start();

        int exitCode = process.waitFor();
        outputThread.join();

        long duration = System.currentTimeMillis() - startTime;
        logger.info("Claude CLI finished in {}ms with exit code {}", duration, exitCode);

        if (exitCode != 0) {
            String errorMsg;
            synchronized (fullOutput) {
                errorMsg = fullOutput.toString();
            }
            logger.error("Claude CLI exited with code {}. Output:\n{}", exitCode, errorMsg);
            if (isThrottlingError(errorMsg)) {
                logger.warn("Detected throttling error for sessionId: {}", sessionId);
                throw new ClaudeThrottledException("Claude API throttled: " + errorMsg);
            }
            throw new IOException("Claude CLI failed: " + errorMsg);
        }

        synchronized (fullOutput) {
            return fullOutput.toString();
        }
    }

    private boolean isValidUUID(String s) {
        try {
            UUID.fromString(s);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean isThrottlingError(String output) {
        if (output == null) return false;
        String lc = output.toLowerCase();
        return lc.contains("rate limit") || lc.contains("throttled") || lc.contains("quota exceeded") ||
               lc.contains("too many requests") || lc.contains("429") || lc.contains("rate_limit_exceeded");
    }

    private String parseAndFormatClaudeOutput(String line, long elapsed) {
        try {
            JsonObject json = JsonParser.parseString(line).getAsJsonObject();
            String type = json.has("type") ? json.get("type").getAsString() : "";

            if ("system".equals(type)) {
                String subtype = json.has("subtype") ? json.get("subtype").getAsString() : "";
                if ("init".equals(subtype)) {
                    String sessionId = json.has("session_id") ? json.get("session_id").getAsString() : "unknown";
                    String sysKey = getSystemInfoKey(json);
                    if (!loggedSystemInfo.contains(sysKey)) {
                        loggedSystemInfo.add(sysKey);
                        StringBuilder info = new StringBuilder();
                        info.append("[").append(elapsed).append(" ms] Claude System Init: session=")
                            .append(sessionId);
                        if (json.has("model")) info.append(", model=").append(json.get("model").getAsString());
                        if (json.has("cwd")) info.append(", cwd=").append(json.get("cwd").getAsString());
                        if (json.has("tools") && json.get("tools").isJsonArray())
                            info.append(", tools=[").append(json.getAsJsonArray("tools").size()).append(" available]");
                        return info.toString();
                    } else {
                        return "[" + elapsed + " ms] Claude Session Ready: " + sessionId;
                    }
                }
            } else if ("assistant".equals(type)) {
                if (json.has("message") && json.get("message").isJsonObject()) {
                    JsonObject message = json.getAsJsonObject("message");
                    if (message.has("content") && message.get("content").isJsonArray()) {
                        JsonArray content = message.getAsJsonArray("content");
                        StringBuilder text = new StringBuilder();
                        for (JsonElement el : content) {
                            JsonObject obj = el.getAsJsonObject();
                            if ("text".equals(obj.get("type").getAsString())) {
                                if (text.length() > 0) text.append("\n");
                                text.append(obj.get("text").getAsString());
                            }
                        }
                        if (text.length() > 0) {
                            String msg = text.toString();
                            if (msg.length() > 500) {
                                msg = msg.substring(0, 500) + "... [truncated " + (msg.length() - 500) + " chars]";
                            }
                            return "[" + elapsed + " ms] Claude Response: " + msg;
                        }
                    }
                }
            }

            return "[" + elapsed + " ms] Claude Event: " + type + (json.has("subtype") ? "." + json.get("subtype").getAsString() : "");

        } catch (JsonSyntaxException | IllegalStateException e) {
            return "[" + elapsed + " ms] " + line;
        }
    }

    private String getSystemInfoKey(JsonObject json) {
        StringBuilder key = new StringBuilder();
        if (json.has("model")) key.append("model:").append(json.get("model").getAsString()).append(";");
        if (json.has("cwd")) key.append("cwd:").append(json.get("cwd").getAsString()).append(";");
        if (json.has("tools") && json.get("tools").isJsonArray())
            key.append("tools:").append(json.getAsJsonArray("tools").size()).append(";");
        return key.toString();
    }
}

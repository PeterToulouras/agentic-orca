package orca.claude;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ClaudeCodeFacadeTest {

    @TempDir
    Path tempDir;

    private ClaudeCodeFacade facade;
    private Path mockCliScript;

    @BeforeEach
    public void setup() throws IOException {
        mockCliScript = tempDir.resolve("mock-claude-cli");
        facade = new ClaudeCodeFacade(mockCliScript.toString());
    }


    private void createMockCliScript(String output, int exitCode) throws IOException {
        String scriptContent;
        if (System.getProperty("os.name").toLowerCase().contains("win")) {
            scriptContent = String.format(
                "@echo off\n" +
                "REM Ignore all arguments\n" +
                "echo %s\n" +
                "exit %d\n",
                output.replace("\n", "\necho "),
                exitCode
            );
            Path batPath = Paths.get(mockCliScript.toString() + ".bat");
            Files.write(batPath, scriptContent.getBytes());
            batPath.toFile().setExecutable(true);
            mockCliScript = batPath;
        } else {
            // Use echo -e and escape double quotes inside output
            scriptContent = String.format(
                "#!/bin/bash\n" +
                "# Mock Claude CLI script for testing\n" +
                "shift $(( $# ))\n" +   // consume all args to prevent error
                "echo -e \"%s\"\n" +
                "exit %d\n",
                output.replace("\"", "\\\""),
                exitCode
            );
            Files.write(mockCliScript, scriptContent.getBytes());
            mockCliScript.toFile().setExecutable(true);
        }
    }
}

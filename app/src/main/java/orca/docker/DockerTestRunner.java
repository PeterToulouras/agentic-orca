package orca.docker;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class DockerTestRunner {

    /**
     * Runs unit tests inside a Docker sandbox.
     *
     * @param repoPath the local path to the cloned repository
     * @return the test output logs
     * @throws IOException if process execution fails
     * @throws InterruptedException if the test process is interrupted
     */
    public String runUnitTests(String repoPath) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(
            "docker", "run", "--rm",
            "-v", repoPath + ":/workspace",
            "-w", "/workspace",
            "openjdk:21",
            "sh", "-c", "./gradlew test"
        );

        Process process = builder.start();

        StringBuilder output = new StringBuilder();
        try (BufferedReader reader =
                     new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append(System.lineSeparator());
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new IOException("Unit tests failed with exit code " + exitCode);
        }

        return output.toString();
    }
}

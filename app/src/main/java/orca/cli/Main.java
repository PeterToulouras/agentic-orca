package orca.cli;

import io.github.cdimascio.dotenv.Dotenv;
import orca.dagger.component.DaggerOrcaComponent;
import orca.dagger.component.OrcaComponent;
import orca.github.GitHubWebhookListener;

public class Main {

    public static void main(String[] args) {
        // Load environment variables from .env file (falls back to system env vars)
        Dotenv dotenv = Dotenv.configure()
                .ignoreIfMissing()
                .load();

        String githubToken = dotenv.get("GITHUB_TOKEN");
        String claudeCliPath = dotenv.get("CLAUDE_CLI_PATH", "claude");
        int port = Integer.parseInt(dotenv.get("SERVER_PORT", "8080"));

        if (githubToken == null || githubToken.isEmpty()) {
            System.err.println("ERROR: GITHUB_TOKEN environment variable is required");
            System.err.println("Please set it in .env file or as an environment variable");
            System.exit(1);
        }

        System.out.println("Starting Agentic Orca...");
        System.out.println("GitHub Token: " + maskToken(githubToken));
        System.out.println("Claude CLI Path: " + claudeCliPath);
        System.out.println("Server Port: " + port);

        OrcaComponent component = DaggerOrcaComponent.factory()
            .create(githubToken, claudeCliPath);

        GitHubWebhookListener listener = component.githubWebhookListener();

        System.out.println("Starting GitHub webhook listener on port " + port);
        listener.start(port);
    }

    private static String maskToken(String token) {
        if (token == null || token.length() < 8) {
            return "****";
        }
        return token.substring(0, 4) + "****" + token.substring(token.length() - 4);
    }
}
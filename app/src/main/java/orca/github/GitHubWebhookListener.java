package orca.github;

import static spark.Spark.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import orca.worker.OrcaWorker;

import javax.inject.Inject;

/**
 * Simple HTTP server that listens for GitHub webhook issue events.
 */
public class GitHubWebhookListener {

    private static final Logger logger = LoggerFactory.getLogger(GitHubWebhookListener.class);
    
    private final OrcaWorker orcaWorker;

    @Inject
    public GitHubWebhookListener(OrcaWorker orcaWorker) {
        this.orcaWorker = orcaWorker;
        logger.info("GitHubWebhookListener initialized");
    }

    /**
     * Starts the webhook listener on the given port.
     *
     * @param port HTTP port to listen on
     */
    public void start(int port) {
        logger.info("Starting GitHub webhook listener on port {}", port);
        port(port);

        post("/webhook", (req, res) -> {
            String payload = req.body();
            String eventType = req.headers("X-GitHub-Event");
            String contentType = req.headers("Content-Type");
            
            logger.info("Received GitHub webhook event: {}", eventType);
            logger.info("Content-Type: {}", contentType);
            logger.debug("Payload size: {} bytes", payload != null ? payload.length() : 0);
            logger.debug("Raw payload: {}", payload != null && payload.length() < 500 ? payload : (payload != null ? payload.substring(0, 500) + "..." : "null"));

            // Validate payload before parsing
            if (payload == null || payload.trim().isEmpty()) {
                logger.error("Received empty payload");
                res.status(400);
                return "Bad Request: Empty payload";
            }

            if ("issues".equals(eventType)) {
                JsonObject json;
                try {
                    json = JsonParser.parseString(payload).getAsJsonObject();
                } catch (Exception e) {
                    logger.error("Failed to parse JSON payload. First 200 chars: {}", 
                        payload.length() > 200 ? payload.substring(0, 200) + "..." : payload);
                    logger.error("JSON parsing error", e);
                    res.status(400);
                    return "Bad Request: Invalid JSON";
                }
                String action = json.get("action").getAsString();
                
                logger.info("Processing issues event with action: {}", action);

                if ("opened".equals(action) || "edited".equals(action)) {
                    JsonObject issue = json.getAsJsonObject("issue");
                    String issueId = issue.get("number").getAsString();
                    String repoName = json.getAsJsonObject("repository").get("full_name").getAsString();
                    String issueBody = issue.get("body").getAsString();

                    String fullIssueId = repoName + "#" + issueId;
                    logger.info("Processing GitHub issue: {} (action: {})", fullIssueId, action);

                    orcaWorker.processNewIssue(fullIssueId, issueBody);

                    res.status(200);
                    logger.info("Successfully handled issue event for {}", fullIssueId);
                    return "Processed issue " + fullIssueId;
                } else {
                    logger.debug("Ignoring unsupported issue action: {}", action);
                }
            } else if ("issue_comment".equals(eventType)) {
                JsonObject json;
                try {
                    json = JsonParser.parseString(payload).getAsJsonObject();
                } catch (Exception e) {
                    logger.error("Failed to parse JSON payload for issue_comment. First 200 chars: {}", 
                        payload.length() > 200 ? payload.substring(0, 200) + "..." : payload);
                    logger.error("JSON parsing error", e);
                    res.status(400);
                    return "Bad Request: Invalid JSON";
                }
                String action = json.get("action").getAsString();
                
                logger.info("Processing issue_comment event with action: {}", action);

                if ("created".equals(action)) {
                    JsonObject comment = json.getAsJsonObject("comment");
                    JsonObject issue = json.getAsJsonObject("issue");
                    String issueId = issue.get("number").getAsString();
                    String repoName = json.getAsJsonObject("repository").get("full_name").getAsString();
                    String commentBody = comment.get("body").getAsString();
                    String commentAuthor = comment.getAsJsonObject("user").get("login").getAsString();

                    String fullIssueId = repoName + "#" + issueId;
                    logger.info("Processing comment from @{} on GitHub issue: {}", commentAuthor, fullIssueId);

                    orcaWorker.processIssueComment(fullIssueId, commentBody, commentAuthor);

                    res.status(200);
                    logger.info("Successfully handled comment event for issue {}", fullIssueId);
                    return "Processed comment on issue " + fullIssueId;
                } else {
                    logger.debug("Ignoring unsupported issue_comment action: {}", action);
                }
            } else if ("pull_request_review".equals(eventType)) {
                JsonObject json;
                try {
                    json = JsonParser.parseString(payload).getAsJsonObject();
                } catch (Exception e) {
                    logger.error("Failed to parse JSON payload for pull_request_review. First 200 chars: {}", 
                        payload.length() > 200 ? payload.substring(0, 200) + "..." : payload);
                    logger.error("JSON parsing error", e);
                    res.status(400);
                    return "Bad Request: Invalid JSON";
                }
                String action = json.get("action").getAsString();
                
                logger.info("Processing pull_request_review event with action: {}", action);

                if ("submitted".equals(action)) {
                    JsonObject review = json.getAsJsonObject("review");
                    JsonObject pullRequest = json.getAsJsonObject("pull_request");
                    String prNumber = pullRequest.get("number").getAsString();
                    String repoName = json.getAsJsonObject("repository").get("full_name").getAsString();
                    String reviewBody = review.has("body") && !review.get("body").isJsonNull() ? review.get("body").getAsString() : "";
                    String reviewAuthor = review.getAsJsonObject("user").get("login").getAsString();
                    String reviewState = review.get("state").getAsString(); // "approved", "changes_requested", "commented"

                    String fullPrId = repoName + "#" + prNumber;
                    logger.info("Processing PR review from @{} on GitHub PR: {} (state: {})", reviewAuthor, fullPrId, reviewState);

                    // Process PR reviews as feedback that should trigger code changes, not just comments
                    orcaWorker.processPullRequestFeedback(fullPrId, reviewBody, reviewAuthor, reviewState);

                    res.status(200);
                    logger.info("Successfully handled PR review event for {}", fullPrId);
                    return "Processed PR review on " + fullPrId;
                } else {
                    logger.debug("Ignoring unsupported pull_request_review action: {}", action);
                }
            } else if ("pull_request".equals(eventType)) {
                // For now, just acknowledge pull_request events without processing
                logger.info("Received pull_request event - acknowledging but not processing");
                res.status(200);
                return "Pull request event acknowledged";
            } else {
                logger.warn("Received unsupported GitHub event type: {}", eventType);
            }

            res.status(400);
            logger.warn("Returning 400 for unsupported event type: {}", eventType);
            return "Unsupported event";
        });
        
        logger.info("GitHub webhook listener started successfully on port {}", port);
    }
}

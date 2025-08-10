package orca.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import orca.claude.ClaudeCodeFacade;
import orca.github.GitHubFacade;
import orca.github.PullRequestManager;
import orca.docker.DockerTestRunner;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.io.IOException;
import java.util.Optional;

/**
 * Main orchestration worker that handles GitHub webhook events,
 * communicates with Claude CLI, manages session state,
 * and posts status comments on GitHub.
 */
@Singleton
public class OrcaWorker {

    private static final Logger logger = LoggerFactory.getLogger(OrcaWorker.class);
    
    private final GitHubFacade gitHubFacade;
    private final ClaudeCodeFacade claudeCodeFacade;
    private final DockerTestRunner dockerTestRunner;
    private final PullRequestManager pullRequestManager;
    private final SessionManager sessionManager;

    @Inject
    public OrcaWorker(
            GitHubFacade gitHubFacade,
            ClaudeCodeFacade claudeCodeFacade,
            DockerTestRunner dockerTestRunner,
            PullRequestManager pullRequestManager,
            SessionManager sessionManager) {
        this.gitHubFacade = gitHubFacade;
        this.claudeCodeFacade = claudeCodeFacade;
        this.dockerTestRunner = dockerTestRunner;
        this.pullRequestManager = pullRequestManager;
        this.sessionManager = sessionManager;
        logger.info("OrcaWorker initialized with all dependencies injected");
    }

    public void processNewIssue(String issueId, String issueBody) {
        logger.info("Processing new issue: {}", issueId);
        logger.debug("Issue body length: {} characters", issueBody != null ? issueBody.length() : 0);
        
        try {
            Optional<String> maybeSession = sessionManager.getSession(issueId);
            String sessionId = maybeSession.orElse(null);
            logger.info("Retrieved session for issue {}: {}", issueId, sessionId != null ? "existing session" : "new session");
            
            String prompt = buildPrompt(issueId, issueBody);
            logger.debug("Built prompt for issue {}, length: {} characters", issueId, prompt.length());

            logger.info("Sending issue {} to Claude CLI for processing", issueId);
            String claudeResponse = claudeCodeFacade.sendCodeRequest(prompt, sessionId);

            logger.info("Claude CLI completed processing for issue {}", issueId);

            // Update session if needed (optional)
            String newSessionId = extractSessionIdFromResponse(claudeResponse);
            if (newSessionId != null && !newSessionId.equals(sessionId)) {
                logger.info("Updating session for issue {} from {} to {}", issueId, sessionId, newSessionId);
                sessionManager.createOrUpdateSession(issueId, newSessionId);
            }

            // Parse success/failure boolean from Claude response
            boolean success = parseSuccessFromResponse(claudeResponse);
            logger.info("Claude processing result for issue {}: {}", issueId, success ? "SUCCESS" : "FAILURE");

            String comment = success
                    ? "✅ Claude successfully processed the request and updated the PR."
                    : "❌ Claude reported a failure during processing.";

            logger.info("Posting status comment to GitHub for issue {}", issueId);
            gitHubFacade.postComment(
                    extractOwner(issueId),
                    extractRepo(issueId),
                    extractIssueNumber(issueId),
                    comment
            );
            logger.info("Successfully posted status comment for issue {}", issueId);

        } catch (IOException | InterruptedException e) {
            logger.error("Failed to process issue {}: {}", issueId, e.getMessage(), e);
            
            // Post failure comment to GitHub
            try {
                logger.info("Attempting to post error comment for failed issue {}", issueId);
                gitHubFacade.postComment(
                        extractOwner(issueId),
                        extractRepo(issueId),
                        extractIssueNumber(issueId),
                        "❌ Sorry, I encountered an error processing this issue. Please try again later."
                );
                logger.info("Posted error comment for issue {}", issueId);
            } catch (IOException postErrorException) {
                logger.error("Failed to post error comment for issue {}: {}", issueId, postErrorException.getMessage(), postErrorException);
            }
        }
    }

    /**
     * Processes a comment on an existing GitHub issue, maintaining conversation context.
     * 
     * @param issueId The GitHub issue ID in format "owner/repo#number"
     * @param commentBody The comment content from the user
     * @param commentAuthor The GitHub username of the comment author
     */
    public void processIssueComment(String issueId, String commentBody, String commentAuthor) {
        logger.info("Processing comment on issue {} from user @{}", issueId, commentAuthor);
        logger.debug("Comment body length: {} characters", commentBody != null ? commentBody.length() : 0);
        
        try {
            // Get existing session for this issue (should exist from initial issue processing)
            Optional<String> maybeSession = sessionManager.getSession(issueId);
            String sessionId = maybeSession.orElse(null);
            logger.info("Retrieved session for issue comment {}: {}", issueId, sessionId != null ? "existing session found" : "no existing session");
            
            // Build prompt that includes the comment context
            String prompt = buildCommentPrompt(issueId, commentBody, commentAuthor);
            logger.debug("Built comment prompt for issue {}, length: {} characters", issueId, prompt.length());

            logger.info("Sending comment from @{} on issue {} to Claude CLI", commentAuthor, issueId);
            String claudeResponse = claudeCodeFacade.sendCodeRequest(prompt, sessionId);

            logger.info("Claude CLI completed processing comment on issue {}", issueId);

            // Update session if needed
            String newSessionId = extractSessionIdFromResponse(claudeResponse);
            if (newSessionId != null && !newSessionId.equals(sessionId)) {
                logger.info("Updating session for issue comment {} from {} to {}", issueId, sessionId, newSessionId);
                sessionManager.createOrUpdateSession(issueId, newSessionId);
            }

            // For comments, we'll post Claude's actual response instead of just success/failure
            String responseComment = formatClaudeResponseAsComment(claudeResponse);
            logger.info("Formatted Claude response for issue {}, final comment length: {} characters", issueId, responseComment.length());

            logger.info("Posting Claude response comment to GitHub for issue {}", issueId);
            gitHubFacade.postComment(
                    extractOwner(issueId),
                    extractRepo(issueId),
                    extractIssueNumber(issueId),
                    responseComment
            );
            logger.info("Successfully posted Claude response comment for issue {}", issueId);

        } catch (IOException | InterruptedException e) {
            logger.error("Failed to process comment on issue {} from @{}: {}", issueId, commentAuthor, e.getMessage(), e);
            
            // Post error comment
            try {
                logger.info("Attempting to post error comment for failed comment processing on issue {}", issueId);
                gitHubFacade.postComment(
                        extractOwner(issueId),
                        extractRepo(issueId),
                        extractIssueNumber(issueId),
                        "❌ Sorry, I encountered an error processing your comment. Please try again."
                );
                logger.info("Posted error comment for comment processing failure on issue {}", issueId);
            } catch (IOException postErrorException) {
                logger.error("Failed to post error comment for comment processing on issue {}: {}", issueId, postErrorException.getMessage(), postErrorException);
            }
        }
    }

    private boolean parseSuccessFromResponse(String response) {
        // TODO: Implement robust parsing based on your Claude CLI output
        return response.toLowerCase().contains("success");
    }

    private String buildPrompt(String issueId, String issueBody) {
        return "Issue " + issueId + ":\n" + issueBody + "\nPlease analyze, apply patch, run tests, and create or update the PR. Return 'success' or 'failure'.";
    }

    private String buildCommentPrompt(String issueId, String commentBody, String commentAuthor) {
        return "Comment from @" + commentAuthor + " on issue " + issueId + ":\n" + commentBody + 
               "\nPlease respond to this comment in the context of our ongoing conversation about this issue.";
    }

    private String formatClaudeResponseAsComment(String claudeResponse) {
        // Format Claude's response as a GitHub comment
        // Add a header to indicate it's from Claude and clean up the response
        String cleanResponse = claudeResponse.trim();
        
        // If the response is very long, truncate it
        if (cleanResponse.length() > 5000) {
            cleanResponse = cleanResponse.substring(0, 4900) + "\n\n... (response truncated)";
        }
        
        return "🤖 **Claude Response:**\n\n" + cleanResponse;
    }

    private String extractSessionIdFromResponse(String response) {
        // TODO: Implement based on your CLI's actual response format
        return null;
    }

    private String extractOwner(String issueId) {
        String[] parts = issueId.split("/");
        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid issueId format: " + issueId);
        }
        return parts[0];
    }

    private String extractRepo(String issueId) {
        String[] parts = issueId.split("/");
        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid issueId format: " + issueId);
        }
        String[] repoParts = parts[1].split("#");
        if (repoParts.length < 2) {
            throw new IllegalArgumentException("Invalid issueId format: " + issueId);
        }
        return repoParts[0];
    }

    private int extractIssueNumber(String issueId) {
        String[] parts = issueId.split("#");
        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid issueId format: " + issueId);
        }
        try {
            return Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid issue number in issueId: " + issueId, e);
        }
    }
}

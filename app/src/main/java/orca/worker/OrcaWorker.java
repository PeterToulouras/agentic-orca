package orca.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import orca.claude.ClaudeCodeFacade;
import orca.claude.ClaudeThrottledException;
import orca.github.GitHubFacade;
import orca.github.PullRequestManager;
import orca.docker.DockerTestRunner;
import orca.template.IssueArgumentParser;
import orca.template.TemplateEngine;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.io.IOException;
import java.util.Map;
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
    private final IssueArgumentParser argumentParser;
    private final TemplateEngine templateEngine;

    @Inject
    public OrcaWorker(
            GitHubFacade gitHubFacade,
            ClaudeCodeFacade claudeCodeFacade,
            DockerTestRunner dockerTestRunner,
            PullRequestManager pullRequestManager,
            SessionManager sessionManager,
            IssueArgumentParser argumentParser,
            TemplateEngine templateEngine) {
        this.gitHubFacade = gitHubFacade;
        this.claudeCodeFacade = claudeCodeFacade;
        this.dockerTestRunner = dockerTestRunner;
        this.pullRequestManager = pullRequestManager;
        this.sessionManager = sessionManager;
        this.argumentParser = argumentParser;
        this.templateEngine = templateEngine;
        logger.info("OrcaWorker initialized with all dependencies injected");
    }

    public void processNewIssue(String issueId, String issueBody) {
        logger.info("Processing new issue: {}", issueId);
        logger.debug("Issue body length: {} characters", issueBody != null ? issueBody.length() : 0);
        
        try {
            // For new issues, always start with a fresh session to avoid conflicts
            // Don't reuse existing sessions to prevent "Session ID already in use" errors
            String sessionId = null;
            logger.info("Starting fresh session for new issue: {}", issueId);
            
            String prompt = buildPromptFromTemplate(issueId, issueBody);
            logger.debug("Built prompt for issue {}, length: {} characters", issueId, prompt.length());

            logger.info("Sending issue {} to Claude CLI for processing", issueId);
            String claudeResponse = claudeCodeFacade.sendCodeRequest(prompt, sessionId);

            logger.info("Claude CLI completed processing for issue {}", issueId);

            // Extract and store session ID from response
            String newSessionId = extractSessionIdFromResponse(claudeResponse);
            if (newSessionId != null) {
                if (sessionId == null) {
                    // New session created
                    logger.info("Creating new session for issue {}: {}", issueId, newSessionId);
                    sessionManager.createOrUpdateSession(issueId, newSessionId);
                } else if (!newSessionId.equals(sessionId)) {
                    // Session ID changed
                    logger.info("Updating session for issue {} from {} to {}", issueId, sessionId, newSessionId);
                    sessionManager.createOrUpdateSession(issueId, newSessionId);
                } else {
                    // Session ID unchanged
                    logger.debug("Session ID unchanged for issue {}: {}", issueId, sessionId);
                }
            } else {
                logger.warn("Could not extract session ID from Claude response for issue {}", issueId);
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

        } catch (ClaudeThrottledException e) {
            logger.warn("Claude API is being throttled for issue {}, skipping GitHub comment to avoid spam: {}", issueId, e.getMessage());
            // Do not post error comment to GitHub when throttled to avoid spamming the issue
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
        
        // Validate inputs early
        if (issueId == null || issueId.trim().isEmpty()) {
            logger.error("Invalid issueId provided for comment processing: {}", issueId);
            return;
        }
        
        if (commentAuthor == null || commentAuthor.trim().isEmpty()) {
            logger.warn("Missing comment author for issue {}, using 'unknown'", issueId);
            commentAuthor = "unknown";
        }
        
        // CRITICAL: Ignore comments that start with our bot error messages to prevent infinite loops
        if (commentBody != null && (
            commentBody.startsWith("❌ Sorry, I encountered an error processing your comment") ||
            commentBody.startsWith("❌ Sorry, I encountered an error processing this issue") ||
            commentBody.startsWith("❌ Sorry, I encountered an unexpected error") ||
            commentBody.startsWith("❌ Claude reported a failure") ||
            commentBody.startsWith("✅ Claude successfully processed") ||
            commentBody.startsWith("🤖 **Claude Response:**")
        )) {
            logger.info("Ignoring bot-generated comment on issue {} to prevent processing loops", issueId);
            return;
        }
        
        try {
            // For comments, start fresh sessions to avoid "Session ID already in use" conflicts
            // Each interaction should be independent to prevent Claude CLI session conflicts
            String sessionId = null;
            logger.info("Starting fresh session for comment on issue: {}", issueId);
            
            // Build prompt that includes the comment context
            String prompt = buildCommentPromptFromTemplate(issueId, commentBody, commentAuthor);
            logger.debug("Built comment prompt for issue {}, length: {} characters", issueId, prompt.length());

            logger.info("Sending comment from @{} on issue {} to Claude CLI", commentAuthor, issueId);
            String claudeResponse = claudeCodeFacade.sendCodeRequest(prompt, sessionId);

            logger.info("Claude CLI completed processing comment on issue {}", issueId);

            // Extract and store session ID from response
            String newSessionId = extractSessionIdFromResponse(claudeResponse);
            if (newSessionId != null) {
                if (sessionId == null) {
                    // No existing session - this shouldn't happen for comments but handle it
                    logger.warn("No existing session found for comment on issue {}, creating new session: {}", issueId, newSessionId);
                    sessionManager.createOrUpdateSession(issueId, newSessionId);
                } else if (!newSessionId.equals(sessionId)) {
                    // Session ID changed
                    logger.info("Updating session for issue comment {} from {} to {}", issueId, sessionId, newSessionId);
                    sessionManager.createOrUpdateSession(issueId, newSessionId);
                } else {
                    // Session ID unchanged
                    logger.debug("Session ID unchanged for comment on issue {}: {}", issueId, sessionId);
                }
            } else {
                logger.warn("Could not extract session ID from Claude response for comment on issue {}", issueId);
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

        } catch (ClaudeThrottledException e) {
            logger.warn("Claude API is being throttled for comment on issue {} from @{}, skipping GitHub comment to avoid spam: {}", issueId, commentAuthor, e.getMessage());
            // Do not post error comment to GitHub when throttled to avoid spamming the issue
        } catch (IOException | InterruptedException e) {
            logger.error("Failed to process comment on issue {} from @{}: {}", issueId, commentAuthor, e.getMessage(), e);
            
            // Post error comment with more helpful information for debugging
            try {
                logger.info("Attempting to post error comment for failed comment processing on issue {}", issueId);
                String errorDetails = "";
                if (e.getMessage() != null && e.getMessage().contains("Claude CLI exited with code")) {
                    errorDetails = " (Claude CLI execution failed)";
                } else if (e instanceof InterruptedException) {
                    errorDetails = " (Processing was interrupted)";
                } else {
                    errorDetails = " (IO error during processing)";
                }
                
                gitHubFacade.postComment(
                        extractOwner(issueId),
                        extractRepo(issueId),
                        extractIssueNumber(issueId),
                        "❌ Sorry, I encountered an error processing your comment. Please try again." + errorDetails
                );
                logger.info("Posted error comment for comment processing failure on issue {}", issueId);
            } catch (IOException postErrorException) {
                logger.error("Failed to post error comment for comment processing on issue {}: {}", issueId, postErrorException.getMessage(), postErrorException);
            }
        } catch (Exception e) {
            logger.error("Unexpected error processing comment on issue {} from @{}: {}", issueId, commentAuthor, e.getMessage(), e);
            
            // Post generic error comment for unexpected exceptions
            try {
                gitHubFacade.postComment(
                        extractOwner(issueId),
                        extractRepo(issueId),
                        extractIssueNumber(issueId),
                        "❌ Sorry, I encountered an unexpected error processing your comment. Please try again."
                );
            } catch (IOException postErrorException) {
                logger.error("Failed to post error comment for unexpected exception on issue {}: {}", issueId, postErrorException.getMessage(), postErrorException);
            }
        }
    }

    /**
     * Processes feedback on a Pull Request (reviews, comments) by making code changes
     * and creating new commits, rather than just posting response comments.
     * 
     * @param prId The GitHub PR ID in format "owner/repo#number"
     * @param feedbackBody The feedback content from the reviewer
     * @param reviewAuthor The GitHub username of the reviewer
     * @param reviewState The review state ("approved", "changes_requested", "commented")
     */
    public void processPullRequestFeedback(String prId, String feedbackBody, String reviewAuthor, String reviewState) {
        logger.info("Processing PR feedback on {} from @{} (state: {})", prId, reviewAuthor, reviewState);
        logger.debug("Feedback body length: {} characters", feedbackBody != null ? feedbackBody.length() : 0);
        
        // Validate inputs early
        if (prId == null || prId.trim().isEmpty()) {
            logger.error("Invalid prId provided for PR feedback processing: {}", prId);
            return;
        }
        
        if (reviewAuthor == null || reviewAuthor.trim().isEmpty()) {
            logger.warn("Missing review author for PR {}, using 'unknown'", prId);
            reviewAuthor = "unknown";
        }
        
        try {
            // Start fresh session for PR feedback to avoid conflicts
            String sessionId = null;
            logger.info("Starting fresh session for PR feedback on: {}", prId);
            
            // Build prompt that focuses on making code changes based on feedback
            String prompt = buildPullRequestFeedbackPrompt(prId, feedbackBody, reviewAuthor, reviewState);
            logger.debug("Built PR feedback prompt for {}, length: {} characters", prId, prompt.length());

            logger.info("Sending PR feedback from @{} on {} to Claude CLI for code revision", reviewAuthor, prId);
            String claudeResponse = claudeCodeFacade.sendCodeRequest(prompt, sessionId);

            logger.info("Claude CLI completed processing PR feedback on {}", prId);

            // Extract and store session ID from response
            String newSessionId = extractSessionIdFromResponse(claudeResponse);
            if (newSessionId != null) {
                logger.info("Creating session for PR feedback {}: {}", prId, newSessionId);
                sessionManager.createOrUpdateSession(prId, newSessionId);
            } else {
                logger.warn("Could not extract session ID from Claude response for PR feedback {}", prId);
            }

            // Parse success/failure boolean from Claude response
            boolean success = parseSuccessFromResponse(claudeResponse);
            logger.info("Claude PR feedback processing result for {}: {}", prId, success ? "SUCCESS" : "FAILURE");

            // Post a status comment indicating code changes were made (not the full response)
            String statusComment = success
                    ? "✅ Claude processed your feedback, updated the code, and pushed changes to the PR. Please review the latest commits."
                    : "❌ Claude encountered issues processing your feedback. Please check the logs or try again.";

            logger.info("Posting PR feedback status comment to GitHub for {}", prId);
            gitHubFacade.postComment(
                    extractOwner(prId),
                    extractRepo(prId),
                    extractIssueNumber(prId),
                    statusComment
            );
            logger.info("Successfully posted PR feedback status comment for {}", prId);

        } catch (ClaudeThrottledException e) {
            logger.warn("Claude API is being throttled for PR feedback {} from @{}, skipping GitHub comment to avoid spam: {}", prId, reviewAuthor, e.getMessage());
        } catch (IOException | InterruptedException e) {
            logger.error("Failed to process PR feedback {} from @{}: {}", prId, reviewAuthor, e.getMessage(), e);
            
            try {
                logger.info("Attempting to post error comment for failed PR feedback processing on {}", prId);
                gitHubFacade.postComment(
                        extractOwner(prId),
                        extractRepo(prId),
                        extractIssueNumber(prId),
                        "❌ Sorry, I encountered an error processing your PR feedback. Please try again."
                );
                logger.info("Posted error comment for PR feedback processing failure on {}", prId);
            } catch (IOException postErrorException) {
                logger.error("Failed to post error comment for PR feedback processing on {}: {}", prId, postErrorException.getMessage(), postErrorException);
            }
        } catch (Exception e) {
            logger.error("Unexpected error processing PR feedback {} from @{}: {}", prId, reviewAuthor, e.getMessage(), e);
            
            try {
                gitHubFacade.postComment(
                        extractOwner(prId),
                        extractRepo(prId),
                        extractIssueNumber(prId),
                        "❌ Sorry, I encountered an unexpected error processing your PR feedback. Please try again."
                );
            } catch (IOException postErrorException) {
                logger.error("Failed to post error comment for unexpected exception on PR {}: {}", prId, postErrorException.getMessage(), postErrorException);
            }
        }
    }

    private boolean parseSuccessFromResponse(String response) {
        // TODO: Implement robust parsing based on your Claude CLI output
        return response.toLowerCase().contains("success");
    }

    /**
     * Builds a prompt using the template system for issue processing.
     */
    private String buildPromptFromTemplate(String issueId, String issueBody) {
        try {
            // Parse arguments from the issue body
            Map<String, String> arguments = argumentParser.parseArguments(issueBody);
            
            // Add issue ID to arguments
            arguments.put("ISSUE_ID", issueId);
            
            // Validate arguments
            if (!argumentParser.validateArguments(arguments)) {
                logger.warn("Issue arguments validation failed for {}, using fallback", issueId);
                return buildFallbackPrompt(issueId, issueBody);
            }
            
            // Get the appropriate template based on task type
            String taskType = arguments.get("TASK_TYPE");
            String templatePath = templateEngine.getTemplatePathForTaskType(taskType);
            
            // Load and process the template
            String template = templateEngine.loadTemplate(templatePath);
            String prompt = templateEngine.processTemplate(template, arguments);
            
            logger.info("Built templated prompt for issue {} with task type: {}", issueId, taskType);
            return prompt;
            
        } catch (IOException e) {
            logger.error("Failed to build templated prompt for issue {}: {}", issueId, e.getMessage(), e);
            return buildFallbackPrompt(issueId, issueBody);
        }
    }
    
    /**
     * Builds a prompt for comment processing with minimal template usage.
     */
    private String buildCommentPromptFromTemplate(String issueId, String commentBody, String commentAuthor) {
        // For comments, use a simpler approach focused on context
        // Sanitize inputs to prevent issues with null or empty values
        String safeCommentBody = commentBody != null ? commentBody.trim() : "";
        String safeAuthor = commentAuthor != null ? commentAuthor.trim() : "unknown";
        String safeIssueId = issueId != null ? issueId : "unknown";
        
        if (safeCommentBody.isEmpty()) {
            logger.warn("Empty comment body detected for issue {} from @{}", safeIssueId, safeAuthor);
            safeCommentBody = "[Empty comment]";
        }
        
        return "Comment from @" + safeAuthor + " on issue " + safeIssueId + ":\n" + safeCommentBody + 
               "\nPlease respond to this comment in the context of our ongoing conversation about this issue.";
    }

    /**
     * Builds a prompt for Pull Request feedback processing that focuses on making code changes.
     */
    private String buildPullRequestFeedbackPrompt(String prId, String feedbackBody, String reviewAuthor, String reviewState) {
        // Sanitize inputs
        String safeFeedbackBody = feedbackBody != null ? feedbackBody.trim() : "";
        String safeAuthor = reviewAuthor != null ? reviewAuthor.trim() : "unknown";
        String safePrId = prId != null ? prId : "unknown";
        String safeReviewState = reviewState != null ? reviewState : "commented";
        
        if (safeFeedbackBody.isEmpty()) {
            logger.warn("Empty feedback body detected for PR {} from @{}", safePrId, safeAuthor);
            safeFeedbackBody = "[No specific feedback provided]";
        }

        StringBuilder prompt = new StringBuilder();
        prompt.append("**⚠️ IMPORTANT DIRECTORY WARNING ⚠️**\n");
        prompt.append("**NOTE: You are currently in the /workspace/agentic-orca directory and you MUST navigate to and work in the /workspace/mindmatch/ directory to proceed. All code changes must be made in the mindmatch project, NOT the agentic-orca project.**\n\n");
        
        prompt.append("# Pull Request Feedback Processing: ").append(safePrId).append("\n\n");
        
        prompt.append("You received feedback on Pull Request ").append(safePrId).append(" from @").append(safeAuthor).append(".\n\n");
        
        prompt.append("**Review State:** ").append(safeReviewState).append("\n");
        prompt.append("**Feedback from @").append(safeAuthor).append(":**\n");
        prompt.append(safeFeedbackBody).append("\n\n");
        
        prompt.append("## CRITICAL: Task Requirements\n\n");
        prompt.append("**Your job is to:**\n");
        prompt.append("1. **Navigate to the correct directory FIRST**\n");
        prompt.append("   - `cd /workspace/mindmatch/`\n");
        prompt.append("2. **Check out the correct feature branch for this PR**\n");
        prompt.append("   - Find the PR branch using: `gh pr view ").append(extractPRNumber(safePrId)).append(" --json headRefName`\n");
        prompt.append("   - Switch to that branch: `git checkout <branch-name>`\n");
        prompt.append("   - Pull latest changes: `git pull origin <branch-name>`\n");
        prompt.append("3. **Read and understand the feedback above**\n");
        prompt.append("4. **Make the necessary code changes** to address the feedback\n");
        prompt.append("5. **Test your changes** to ensure they work correctly\n");
        prompt.append("6. **Commit the changes** with a descriptive commit message\n");
        prompt.append("7. **Push the changes** to update the PR: `git push origin <branch-name>`\n");
        prompt.append("8. **Verify the PR was updated** with your changes\n\n");
        
        if ("changes_requested".equals(safeReviewState)) {
            prompt.append("**This is a \"changes requested\" review - you MUST address the requested changes.**\n\n");
        } else if ("approved".equals(safeReviewState)) {
            prompt.append("**This is an \"approved\" review with additional feedback to consider.**\n\n");
        }
        
        prompt.append("## Important Instructions\n");
        prompt.append("- **DO NOT** just post a comment response\n");
        prompt.append("- **DO** make actual code changes based on the feedback\n");
        prompt.append("- **CRITICAL**: You must be on the correct feature branch for this PR\n");
        prompt.append("- **CRITICAL**: You must push your changes to update the PR\n");
        prompt.append("- Navigate to `/workspace/mindmatch/` before starting\n");
        prompt.append("- Use `gh pr view` to find the correct branch name\n");
        prompt.append("- Return 'success' when changes are pushed and PR is updated, 'failure' if unable to complete\n\n");
        
        prompt.append("## Example Workflow:\n");
        prompt.append("```bash\n");
        prompt.append("# Step 1: Navigate to correct directory\n");
        prompt.append("cd /workspace/mindmatch/\n\n");
        prompt.append("# Step 2: Find and checkout the PR branch\n");
        prompt.append("BRANCH_NAME=$(gh pr view ").append(extractPRNumber(safePrId)).append(" --json headRefName --jq '.headRefName')\n");
        prompt.append("git checkout $BRANCH_NAME\n");
        prompt.append("git pull origin $BRANCH_NAME\n\n");
        prompt.append("# Step 3: Make your code changes based on feedback\n");
        prompt.append("# ... make changes ...\n\n");
        prompt.append("# Step 4: Commit and push\n");
        prompt.append("git add .\n");
        prompt.append("git commit -m \"Address PR feedback: <description>\"\n");
        prompt.append("git push origin $BRANCH_NAME\n");
        prompt.append("```\n\n");
        prompt.append("**CRITICAL**: Start by running `cd /workspace/mindmatch/` before doing ANYTHING else. Then follow this workflow to process the feedback.");
        
        return prompt.toString();
    }
    
    /**
     * Fallback prompt when template processing fails.
     */
    private String buildFallbackPrompt(String issueId, String issueBody) {
        return "Issue " + issueId + ":\n" + issueBody + "\nPlease analyze, apply patch, run tests, and create or update the PR. Return 'success' or 'failure'.";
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
        if (response == null || response.trim().isEmpty()) {
            return null;
        }
        
        // Parse each line of the response looking for system init events with session_id
        String[] lines = response.split("\\r?\\n");
        for (String line : lines) {
            try {
                // Try to parse as JSON
                JsonObject json = JsonParser.parseString(line.trim()).getAsJsonObject();
                
                // Look for system init events that contain session_id
                if (json.has("type") && "system".equals(json.get("type").getAsString()) &&
                    json.has("subtype") && "init".equals(json.get("subtype").getAsString()) &&
                    json.has("session_id")) {
                    
                    String sessionId = json.get("session_id").getAsString();
                    logger.debug("Extracted session ID from Claude response: {}", sessionId);
                    return sessionId;
                }
            } catch (Exception e) {
                // Ignore lines that aren't valid JSON - they might be regular output
                continue;
            }
        }
        
        logger.debug("No session ID found in Claude response");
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

    private String extractPRNumber(String prId) {
        String[] parts = prId.split("#");
        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid PR number in prId: " + prId);
        }
        return parts[1];
    }
}

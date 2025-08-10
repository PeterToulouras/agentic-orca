package orca.worker;

import orca.claude.ClaudeCodeFacade;
import orca.claude.ClaudeThrottledException;
import orca.docker.DockerTestRunner;
import orca.github.GitHubFacade;
import orca.github.PullRequestManager;
import orca.template.IssueArgumentParser;
import orca.template.TemplateEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class OrcaWorkerTest {

    @Mock
    private GitHubFacade gitHubFacade;

    @Mock
    private ClaudeCodeFacade claudeCodeFacade;

    @Mock
    private DockerTestRunner dockerTestRunner;

    @Mock
    private PullRequestManager pullRequestManager;

    @Mock
    private SessionManager sessionManager;

    @Mock
    private IssueArgumentParser argumentParser;

    @Mock
    private TemplateEngine templateEngine;

    private OrcaWorker orcaWorker;

    @BeforeEach
    public void setup() {
        orcaWorker = new OrcaWorker(
                gitHubFacade,
                claudeCodeFacade,
                dockerTestRunner,
                pullRequestManager,
                sessionManager,
                argumentParser,
                templateEngine
        );
    }

    @Test
    public void testProcessNewIssueSuccess() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#123";
        String issueBody = "Fix the bug in the authentication module";
        String claudeResponse = "Successfully processed the request and updated the PR.";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenReturn(claudeResponse);

        orcaWorker.processNewIssue(issueId, issueBody);

        verify(claudeCodeFacade, times(1)).sendCodeRequest(
                eq("Issue owner/repo#123:\nFix the bug in the authentication module\nPlease analyze, apply patch, run tests, and create or update the PR. Return 'success' or 'failure'."),
                eq(null)
        );
        verify(gitHubFacade, times(1)).postComment(
                "owner", 
                "repo", 
                123, 
                "✅ Claude successfully processed the request and updated the PR."
        );
    }

    @Test
    public void testProcessNewIssueWithExistingSession() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#456";
        String issueBody = "Add new feature";
        String sessionId = "existing-session-123";
        String claudeResponse = "Feature added successfully";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.of(sessionId));
        when(claudeCodeFacade.sendCodeRequest(anyString(), eq(sessionId))).thenReturn(claudeResponse);

        orcaWorker.processNewIssue(issueId, issueBody);

        verify(claudeCodeFacade, times(1)).sendCodeRequest(anyString(), eq(sessionId));
        verify(sessionManager, never()).createOrUpdateSession(anyString(), anyString());
    }

    @Test
    public void testProcessNewIssueFailure() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#789";
        String issueBody = "Complex task";
        String claudeResponse = "Failed to complete the task";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenReturn(claudeResponse);

        orcaWorker.processNewIssue(issueId, issueBody);

        verify(gitHubFacade, times(1)).postComment(
                "owner", 
                "repo", 
                789, 
                "❌ Claude reported a failure during processing."
        );
    }

    @Test
    public void testProcessNewIssueClaudeException() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#101";
        String issueBody = "Test issue";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenThrow(new IOException("Network error"));

        // Should not throw exception, should handle gracefully and post error comment
        orcaWorker.processNewIssue(issueId, issueBody);

        verify(gitHubFacade, times(1)).postComment(
                "owner", 
                "repo", 
                101, 
                "❌ Sorry, I encountered an error processing this issue. Please try again later."
        );
    }

    @Test
    public void testProcessNewIssueGitHubException() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#102";
        String issueBody = "Test issue";
        String claudeResponse = "Success response";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenReturn(claudeResponse);
        doThrow(new IOException("GitHub API error")).when(gitHubFacade).postComment(anyString(), anyString(), anyInt(), anyString());

        // Should not throw exception, should handle gracefully
        orcaWorker.processNewIssue(issueId, issueBody);

        verify(claudeCodeFacade, times(1)).sendCodeRequest(anyString(), any());
    }

    @Test
    public void testExtractOwnerValid() {
        String issueId = "testowner/testrepo#123";
        
        // Using reflection to access private method
        String owner = callPrivateExtractOwner(issueId);
        
        assertEquals("testowner", owner);
    }

    @Test
    public void testExtractRepoValid() {
        String issueId = "testowner/testrepo#123";
        
        String repo = callPrivateExtractRepo(issueId);
        
        assertEquals("testrepo", repo);
    }

    @Test
    public void testExtractIssueNumberValid() {
        String issueId = "testowner/testrepo#456";
        
        int issueNumber = callPrivateExtractIssueNumber(issueId);
        
        assertEquals(456, issueNumber);
    }

    @Test
    public void testExtractOwnerInvalidFormat() {
        String invalidIssueId = "invalidformat";
        
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> {
            callPrivateExtractOwner(invalidIssueId);
        });
        
        assertEquals("Invalid issueId format: invalidformat", exception.getMessage());
    }

    @Test
    public void testExtractRepoInvalidFormat() {
        String invalidIssueId = "owner/repo-without-issue";
        
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> {
            callPrivateExtractRepo(invalidIssueId);
        });
        
        assertEquals("Invalid issueId format: owner/repo-without-issue", exception.getMessage());
    }

    @Test
    public void testExtractIssueNumberInvalidFormat() {
        String invalidIssueId = "owner/repo#notanumber";
        
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> {
            callPrivateExtractIssueNumber(invalidIssueId);
        });
        
        assertEquals("Invalid issue number in issueId: owner/repo#notanumber", exception.getMessage());
    }

    @Test
    public void testParseSuccessFromResponseSuccess() {
        String successResponse = "The operation completed successfully";
        
        boolean result = callPrivateParseSuccessFromResponse(successResponse);
        
        assertEquals(true, result);
    }

    @Test
    public void testParseSuccessFromResponseFailure() {
        String failureResponse = "The operation failed due to an error";
        
        boolean result = callPrivateParseSuccessFromResponse(failureResponse);
        
        assertEquals(false, result);
    }

    @Test
    public void testBuildPrompt() {
        String issueId = "owner/repo#123";
        String issueBody = "Fix authentication bug";
        
        String prompt = callPrivateBuildPrompt(issueId, issueBody);
        
        String expected = "Issue owner/repo#123:\nFix authentication bug\nPlease analyze, apply patch, run tests, and create or update the PR. Return 'success' or 'failure'.";
        assertEquals(expected, prompt);
    }

    @Test
    public void testProcessIssueCommentSuccess() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#123";
        String commentBody = "Can you also add some unit tests?";
        String commentAuthor = "testuser";
        String claudeResponse = "I'll add comprehensive unit tests for the authentication module.";
        String existingSessionId = "session-456";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.of(existingSessionId));
        when(claudeCodeFacade.sendCodeRequest(anyString(), eq(existingSessionId))).thenReturn(claudeResponse);

        orcaWorker.processIssueComment(issueId, commentBody, commentAuthor);

        verify(claudeCodeFacade, times(1)).sendCodeRequest(
                eq("Comment from @testuser on issue owner/repo#123:\nCan you also add some unit tests?\nPlease respond to this comment in the context of our ongoing conversation about this issue."),
                eq(existingSessionId)
        );
        verify(gitHubFacade, times(1)).postComment(
                "owner", 
                "repo", 
                123, 
                "🤖 **Claude Response:**\n\nI'll add comprehensive unit tests for the authentication module."
        );
    }

    @Test
    public void testProcessIssueCommentWithoutExistingSession() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#789";
        String commentBody = "What's the status on this?";
        String commentAuthor = "projectmanager";
        String claudeResponse = "Let me check the current status of this issue.";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), eq(null))).thenReturn(claudeResponse);

        orcaWorker.processIssueComment(issueId, commentBody, commentAuthor);

        verify(claudeCodeFacade, times(1)).sendCodeRequest(anyString(), eq(null));
        verify(gitHubFacade, times(1)).postComment(
                "owner", 
                "repo", 
                789, 
                "🤖 **Claude Response:**\n\nLet me check the current status of this issue."
        );
    }

    @Test
    public void testProcessIssueCommentClaudeException() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#101";
        String commentBody = "Please help with this issue";
        String commentAuthor = "developer";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenThrow(new IOException("Network error"));

        orcaWorker.processIssueComment(issueId, commentBody, commentAuthor);

        verify(gitHubFacade, times(1)).postComment(
                "owner", 
                "repo", 
                101, 
                "❌ Sorry, I encountered an error processing your comment. Please try again. (IO error during processing)"
        );
    }

    @Test
    public void testProcessIssueCommentWithLongResponse() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#456";
        String commentBody = "Can you explain this in detail?";
        String commentAuthor = "analyst";
        
        // Create a very long response (over 5000 characters)
        StringBuilder longResponse = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            longResponse.append("This is a very detailed explanation. ");
        }
        String longClaudeResponse = longResponse.toString();
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenReturn(longClaudeResponse);

        orcaWorker.processIssueComment(issueId, commentBody, commentAuthor);

        // Verify the response was truncated
        verify(gitHubFacade, times(1)).postComment(
                eq("owner"), 
                eq("repo"), 
                eq(456), 
                argThat(comment -> comment.contains("🤖 **Claude Response:**") && 
                                 comment.contains("(response truncated)") &&
                                 comment.length() < longClaudeResponse.length())
        );
    }

    @Test
    public void testProcessNewIssueClaudeThrottledException() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#999";
        String issueBody = "Test issue for throttling";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenThrow(new ClaudeThrottledException("Claude API is being throttled"));

        // Should not throw exception and should NOT post any comment to GitHub
        orcaWorker.processNewIssue(issueId, issueBody);

        // Verify that no comment was posted to GitHub when throttled
        verify(gitHubFacade, never()).postComment(anyString(), anyString(), anyInt(), anyString());
    }

    @Test
    public void testProcessIssueCommentClaudeThrottledException() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#888";
        String commentBody = "Test comment for throttling";
        String commentAuthor = "testuser";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.empty());
        when(claudeCodeFacade.sendCodeRequest(anyString(), any())).thenThrow(new ClaudeThrottledException("Claude API is being throttled"));

        // Should not throw exception and should NOT post any comment to GitHub
        orcaWorker.processIssueComment(issueId, commentBody, commentAuthor);

        // Verify that no comment was posted to GitHub when throttled
        verify(gitHubFacade, never()).postComment(anyString(), anyString(), anyInt(), anyString());
    }

    @Test
    public void testBuildCommentPrompt() {
        String issueId = "owner/repo#456";
        String commentBody = "Please add error handling";
        String commentAuthor = "reviewer";
        
        String prompt = callPrivateBuildCommentPrompt(issueId, commentBody, commentAuthor);
        
        String expected = "Comment from @reviewer on issue owner/repo#456:\nPlease add error handling\nPlease respond to this comment in the context of our ongoing conversation about this issue.";
        assertEquals(expected, prompt);
    }

    @Test
    public void testFormatClaudeResponseAsComment() {
        String claudeResponse = "I've implemented the requested changes and added proper error handling.";
        
        String formatted = callPrivateFormatClaudeResponseAsComment(claudeResponse);
        
        String expected = "🤖 **Claude Response:**\n\nI've implemented the requested changes and added proper error handling.";
        assertEquals(expected, formatted);
    }

    @Test
    public void testFormatClaudeResponseAsCommentWithTrimming() {
        String claudeResponse = "   Response with whitespace   ";
        
        String formatted = callPrivateFormatClaudeResponseAsComment(claudeResponse);
        
        String expected = "🤖 **Claude Response:**\n\nResponse with whitespace";
        assertEquals(expected, formatted);
    }

    // Helper methods to access private methods using reflection
    private String callPrivateExtractOwner(String issueId) {
        try {
            java.lang.reflect.Method method = OrcaWorker.class.getDeclaredMethod("extractOwner", String.class);
            method.setAccessible(true);
            return (String) method.invoke(orcaWorker, issueId);
        } catch (Exception e) {
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }
            throw new RuntimeException(e);
        }
    }

    private String callPrivateExtractRepo(String issueId) {
        try {
            java.lang.reflect.Method method = OrcaWorker.class.getDeclaredMethod("extractRepo", String.class);
            method.setAccessible(true);
            return (String) method.invoke(orcaWorker, issueId);
        } catch (Exception e) {
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }
            throw new RuntimeException(e);
        }
    }

    private int callPrivateExtractIssueNumber(String issueId) {
        try {
            java.lang.reflect.Method method = OrcaWorker.class.getDeclaredMethod("extractIssueNumber", String.class);
            method.setAccessible(true);
            return (int) method.invoke(orcaWorker, issueId);
        } catch (Exception e) {
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }
            throw new RuntimeException(e);
        }
    }

    private boolean callPrivateParseSuccessFromResponse(String response) {
        try {
            java.lang.reflect.Method method = OrcaWorker.class.getDeclaredMethod("parseSuccessFromResponse", String.class);
            method.setAccessible(true);
            return (boolean) method.invoke(orcaWorker, response);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String callPrivateBuildPrompt(String issueId, String issueBody) {
        try {
            java.lang.reflect.Method method = OrcaWorker.class.getDeclaredMethod("buildFallbackPrompt", String.class, String.class);
            method.setAccessible(true);
            return (String) method.invoke(orcaWorker, issueId, issueBody);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String callPrivateBuildCommentPrompt(String issueId, String commentBody, String commentAuthor) {
        try {
            java.lang.reflect.Method method = OrcaWorker.class.getDeclaredMethod("buildCommentPromptFromTemplate", String.class, String.class, String.class);
            method.setAccessible(true);
            return (String) method.invoke(orcaWorker, issueId, commentBody, commentAuthor);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String callPrivateFormatClaudeResponseAsComment(String claudeResponse) {
        try {
            java.lang.reflect.Method method = OrcaWorker.class.getDeclaredMethod("formatClaudeResponseAsComment", String.class);
            method.setAccessible(true);
            return (String) method.invoke(orcaWorker, claudeResponse);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    public void testProcessIssueCommentIgnoresBotMessages() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#123";
        String commentAuthor = "testuser";

        // Test all bot message patterns that should be ignored
        String[] botMessages = {
            "❌ Sorry, I encountered an error processing your comment. Please try again.",
            "❌ Sorry, I encountered an error processing this issue. Please try again later.",
            "❌ Sorry, I encountered an unexpected error processing your comment. Please try again.",
            "❌ Claude reported a failure during processing.",
            "✅ Claude successfully processed the request and updated the PR.",
            "🤖 **Claude Response:**\n\nI've made the requested changes."
        };

        for (String botMessage : botMessages) {
            // Process the bot-generated comment - should be ignored
            orcaWorker.processIssueComment(issueId, botMessage, commentAuthor);
        }

        // Verify that no calls were made to Claude or GitHub for any of the bot messages
        verify(claudeCodeFacade, never()).sendCodeRequest(anyString(), anyString());
        verify(gitHubFacade, never()).postComment(anyString(), anyString(), anyInt(), anyString());
        verify(sessionManager, never()).getSession(anyString());
    }

    @Test
    public void testProcessIssueCommentProcessesUserMessages() throws IOException, InterruptedException, ClaudeThrottledException {
        String issueId = "owner/repo#123";
        String commentBody = "Can you add unit tests for this feature?";
        String commentAuthor = "testuser";
        
        when(sessionManager.getSession(issueId)).thenReturn(Optional.of("test-session"));
        when(claudeCodeFacade.sendCodeRequest(anyString(), eq("test-session"))).thenReturn("I'll add comprehensive unit tests for the feature.");

        // Process a genuine user comment - should be processed
        orcaWorker.processIssueComment(issueId, commentBody, commentAuthor);

        // Verify that the genuine user comment was processed
        verify(sessionManager, times(1)).getSession(issueId);
        verify(claudeCodeFacade, times(1)).sendCodeRequest(anyString(), eq("test-session"));
        verify(gitHubFacade, times(1)).postComment(eq("owner"), eq("repo"), eq(123), anyString());
    }
}
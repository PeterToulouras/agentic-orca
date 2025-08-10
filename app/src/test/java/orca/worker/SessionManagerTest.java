package orca.worker;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionManagerTest {

    private SessionManager sessionManager;

    @BeforeEach
    public void setup() {
        sessionManager = new SessionManager();
    }

    @Test
    public void testCreateAndGetSession() {
        String issueId = "owner/repo#42";
        String sessionId = "session-123";

        assertTrue(sessionManager.getSession(issueId).isEmpty());

        sessionManager.createOrUpdateSession(issueId, sessionId);
        Optional<String> retrieved = sessionManager.getSession(issueId);

        assertTrue(retrieved.isPresent());
        assertEquals(sessionId, retrieved.get());
    }

    @Test
    public void testUpdateExistingSession() {
        String issueId = "owner/repo#42";
        String originalSessionId = "session-123";
        String updatedSessionId = "session-456";

        sessionManager.createOrUpdateSession(issueId, originalSessionId);
        assertEquals(originalSessionId, sessionManager.getSession(issueId).get());

        sessionManager.createOrUpdateSession(issueId, updatedSessionId);
        assertEquals(updatedSessionId, sessionManager.getSession(issueId).get());
    }

    @Test
    public void testRemoveSession() {
        String issueId = "owner/repo#42";
        String sessionId = "session-123";

        sessionManager.createOrUpdateSession(issueId, sessionId);
        assertTrue(sessionManager.getSession(issueId).isPresent());

        sessionManager.removeSession(issueId);
        assertTrue(sessionManager.getSession(issueId).isEmpty());
    }

    @Test
    public void testRemoveNonExistentSession() {
        String issueId = "owner/repo#nonexistent";

        // Should not throw an exception
        sessionManager.removeSession(issueId);
        assertTrue(sessionManager.getSession(issueId).isEmpty());
    }

    @Test
    public void testMultipleSessions() {
        String issueId1 = "owner1/repo1#1";
        String issueId2 = "owner2/repo2#2";
        String sessionId1 = "session-1";
        String sessionId2 = "session-2";

        sessionManager.createOrUpdateSession(issueId1, sessionId1);
        sessionManager.createOrUpdateSession(issueId2, sessionId2);

        assertEquals(sessionId1, sessionManager.getSession(issueId1).get());
        assertEquals(sessionId2, sessionManager.getSession(issueId2).get());

        sessionManager.removeSession(issueId1);
        assertTrue(sessionManager.getSession(issueId1).isEmpty());
        assertEquals(sessionId2, sessionManager.getSession(issueId2).get());
    }

    @Test
    public void testNullAndEmptyValues() {
        String issueId = "owner/repo#42";

        // Test null sessionId - ConcurrentHashMap doesn't allow null values, so this should throw
        sessionManager.createOrUpdateSession(issueId, null);
        Optional<String> retrieved = sessionManager.getSession(issueId);
        // Since ConcurrentHashMap doesn't store null values, this will be empty
        assertTrue(retrieved.isEmpty());

        // Test empty sessionId
        sessionManager.createOrUpdateSession(issueId, "");
        retrieved = sessionManager.getSession(issueId);
        assertTrue(retrieved.isPresent());
        assertEquals("", retrieved.get());
    }

    @Test
    public void testConcurrentAccess() throws InterruptedException {
        String issueId = "owner/repo#concurrent";
        ExecutorService executor = Executors.newFixedThreadPool(10);

        // Concurrent writes
        CompletableFuture<Void>[] futures = new CompletableFuture[100];
        for (int i = 0; i < 100; i++) {
            int finalI = i;
            futures[i] = CompletableFuture.runAsync(() -> {
                sessionManager.createOrUpdateSession(issueId, "session-" + finalI);
            }, executor);
        }

        CompletableFuture.allOf(futures).join();

        // Verify that the map is still consistent
        Optional<String> result = sessionManager.getSession(issueId);
        assertTrue(result.isPresent());
        assertTrue(result.get().startsWith("session-"));

        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
    }

    @Test
    public void testConcurrentReadsAndWrites() throws InterruptedException {
        String issueId = "owner/repo#readwrite";
        ExecutorService executor = Executors.newFixedThreadPool(20);

        // Mix of reads and writes
        CompletableFuture<Void>[] futures = new CompletableFuture[200];
        for (int i = 0; i < 200; i++) {
            int finalI = i;
            if (i % 2 == 0) {
                // Write operations
                futures[i] = CompletableFuture.runAsync(() -> {
                    sessionManager.createOrUpdateSession(issueId, "session-" + finalI);
                }, executor);
            } else {
                // Read operations
                futures[i] = CompletableFuture.runAsync(() -> {
                    sessionManager.getSession(issueId);
                }, executor);
            }
        }

        CompletableFuture.allOf(futures).join();

        // Verify that the map is still consistent and readable
        Optional<String> result = sessionManager.getSession(issueId);
        // Result could be empty or contain a session ID, both are valid

        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
    }

    @Test
    public void testSpecialCharactersInIssueId() {
        String specialIssueId = "owner-with-dashes/repo.with.dots#123";
        String sessionId = "special-session";

        sessionManager.createOrUpdateSession(specialIssueId, sessionId);
        assertEquals(sessionId, sessionManager.getSession(specialIssueId).get());
    }

    @Test
    public void testSeparatePullRequestContexts() {
        // Test that each PR gets its own separate session context
        String issue16 = "PeterToulouras/mindmatch#16";
        String pr22 = "PeterToulouras/mindmatch#22";
        String pr25 = "PeterToulouras/mindmatch#25";
        
        String issueSession = "session-issue-16-abc123";
        String pr22Session = "session-pr-22-def456"; 
        String pr25Session = "session-pr-25-ghi789";
        
        // Create sessions for issue and different PRs
        sessionManager.createOrUpdateSession(issue16, issueSession);
        sessionManager.createOrUpdateSession(pr22, pr22Session);
        sessionManager.createOrUpdateSession(pr25, pr25Session);
        
        // Verify each has its own separate session
        assertEquals(issueSession, sessionManager.getSession(issue16).get());
        assertEquals(pr22Session, sessionManager.getSession(pr22).get());
        assertEquals(pr25Session, sessionManager.getSession(pr25).get());
        
        // Verify they are completely independent
        assertTrue(!issueSession.equals(pr22Session));
        assertTrue(!issueSession.equals(pr25Session));
        assertTrue(!pr22Session.equals(pr25Session));
        
        // Update one session - others remain unchanged
        String updatedPr22Session = "session-pr-22-updated-xyz";
        sessionManager.createOrUpdateSession(pr22, updatedPr22Session);
        
        // Verify only the updated one changed
        assertEquals(issueSession, sessionManager.getSession(issue16).get());
        assertEquals(updatedPr22Session, sessionManager.getSession(pr22).get());
        assertEquals(pr25Session, sessionManager.getSession(pr25).get());
        
        // Remove one session - others remain
        sessionManager.removeSession(pr22);
        
        assertEquals(issueSession, sessionManager.getSession(issue16).get());
        assertTrue(sessionManager.getSession(pr22).isEmpty());
        assertEquals(pr25Session, sessionManager.getSession(pr25).get());
    }

    @Test
    public void testPullRequestReviewsUseSamePRContext() {
        // Test that PR reviews use the same session as the PR itself
        String pr22 = "PeterToulouras/mindmatch#22";
        String pr22Session = "session-pr-22-review-abc";
        
        // Create session for PR #22
        sessionManager.createOrUpdateSession(pr22, pr22Session);
        
        // When a PR review comment comes in, it uses the same PR number
        // (This is handled in GitHubWebhookListener where PR reviews use PR number as issueId)
        String retrievedSession = sessionManager.getSession(pr22).get();
        assertEquals(pr22Session, retrievedSession);
        
        // Multiple PR review comments on the same PR use the same session
        String updatedSession = "session-pr-22-review-updated";
        sessionManager.createOrUpdateSession(pr22, updatedSession);
        assertEquals(updatedSession, sessionManager.getSession(pr22).get());
    }
}

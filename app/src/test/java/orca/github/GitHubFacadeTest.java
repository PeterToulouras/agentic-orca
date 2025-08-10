package orca.github;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GitHubFacadeTest {

    private MockWebServer mockWebServer;
    private GitHubFacade gitHubFacade;
    private String originalApiBase;

    @BeforeEach
    public void setup() throws IOException {
        originalApiBase = GitHubFacade.API_BASE;
        mockWebServer = new MockWebServer();
        mockWebServer.start();
        
        gitHubFacade = new GitHubFacade("test-token");
        
        // Override the API_BASE field for testing
        GitHubFacade.API_BASE = mockWebServer.url("/").toString().replaceAll("/$", "");
    }

    @AfterEach
    public void teardown() throws IOException {
        mockWebServer.shutdown();
        GitHubFacade.API_BASE = originalApiBase;
    }

    @Test
    public void testGetIssueSuccess() throws IOException, InterruptedException {
        String responseBody = "{\"number\":123,\"title\":\"Test Issue\",\"body\":\"Issue description\"}";
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(200)
                .setBody(responseBody)
                .setHeader("Content-Type", "application/json"));

        String result = gitHubFacade.getIssue("owner", "repo", 123);

        assertEquals(responseBody, result);

        RecordedRequest request = mockWebServer.takeRequest();
        assertEquals("GET", request.getMethod());
        assertEquals("/repos/owner/repo/issues/123", request.getPath());
        assertEquals("Bearer test-token", request.getHeader("Authorization"));
        assertEquals("application/vnd.github.v3+json", request.getHeader("Accept"));
    }

    @Test
    public void testGetIssueNotFound() {
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(404)
                .setBody("{\"message\":\"Not Found\"}"));

        IOException exception = assertThrows(IOException.class, () -> {
            gitHubFacade.getIssue("owner", "repo", 999);
        });

        assertTrue(exception.getMessage().contains("Unexpected code"));
    }

    @Test
    public void testPostCommentSuccess() throws IOException, InterruptedException {
        String responseBody = "{\"id\":456,\"body\":\"Test comment\"}";
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(201)
                .setBody(responseBody)
                .setHeader("Content-Type", "application/json"));

        String commentBody = "Test comment";
        String result = gitHubFacade.postComment("owner", "repo", 123, commentBody);

        assertEquals(responseBody, result);

        RecordedRequest request = mockWebServer.takeRequest();
        assertEquals("POST", request.getMethod());
        assertEquals("/repos/owner/repo/issues/123/comments", request.getPath());
        assertEquals("Bearer test-token", request.getHeader("Authorization"));
        assertEquals("application/vnd.github.v3+json", request.getHeader("Accept"));
        assertTrue(request.getHeader("Content-Type").contains("application/json"));
        
        String expectedRequestBody = "{\"body\":\"Test comment\"}";
        assertEquals(expectedRequestBody, request.getBody().readUtf8());
    }

    @Test
    public void testPostCommentWithQuotes() throws IOException, InterruptedException {
        String responseBody = "{\"id\":456,\"body\":\"Test comment with \\\"quotes\\\"\"}";
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(201)
                .setBody(responseBody)
                .setHeader("Content-Type", "application/json"));

        String commentBody = "Test comment with \"quotes\"";
        String result = gitHubFacade.postComment("owner", "repo", 123, commentBody);

        assertEquals(responseBody, result);

        RecordedRequest request = mockWebServer.takeRequest();
        String expectedRequestBody = "{\"body\":\"Test comment with \\\"quotes\\\"\"}";
        assertEquals(expectedRequestBody, request.getBody().readUtf8());
    }

    @Test
    public void testPostCommentUnauthorized() {
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(401)
                .setBody("{\"message\":\"Bad credentials\"}"));

        IOException exception = assertThrows(IOException.class, () -> {
            gitHubFacade.postComment("owner", "repo", 123, "Test comment");
        });

        assertTrue(exception.getMessage().contains("GitHub API request failed: 401") &&
                   exception.getMessage().contains("Bad credentials"));
    }

    @Test
    public void testConstructorAndGetters() {
        String token = "test-token-123";
        GitHubFacade facade = new GitHubFacade(token);
        
        assertEquals(token, facade.getToken());
        assertTrue(facade.getClient() != null);
    }
}
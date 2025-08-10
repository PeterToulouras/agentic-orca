package orca.github;

import okhttp3.*;
import java.io.IOException;
import com.google.gson.JsonObject;
import com.google.gson.Gson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import lombok.Getter;

@Getter
public class GitHubFacade {
    private static final Logger logger = LoggerFactory.getLogger(GitHubFacade.class);
    public static String API_BASE = "https://api.github.com";
    private final OkHttpClient client;
    private final String token;
    private final Gson gson;

    public GitHubFacade(String token) {
        this.token = token;
        this.client = new OkHttpClient();
        this.gson = new Gson();
        logger.info("GitHubFacade initialized with API base: {}", API_BASE);
    }

    private Request.Builder createRequestBuilder(String url) {
        return new Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + token)
            .header("Accept", "application/vnd.github.v3+json");
    }

    public String getIssue(String owner, String repo, int issueNumber) throws IOException {
        String url = String.format("%s/repos/%s/%s/issues/%d", API_BASE, owner, repo, issueNumber);
        Request request = createRequestBuilder(url).get().build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful())
                throw new IOException("Unexpected code " + response);
            return response.body().string();
        }
    }

    public String postComment(String owner, String repo, int issueNumber, String commentBody) throws IOException {
        String url = String.format("%s/repos/%s/%s/issues/%d/comments", API_BASE, owner, repo, issueNumber);
        
        logger.info("Posting comment to GitHub: {}/{} issue #{}", owner, repo, issueNumber);
        logger.debug("Comment body length: {} characters", commentBody.length());
        
        // Validate input
        if (commentBody == null || commentBody.trim().isEmpty()) {
            throw new IllegalArgumentException("Comment body cannot be null or empty");
        }
        
        // Create proper JSON payload using Gson
        JsonObject payload = new JsonObject();
        payload.addProperty("body", commentBody);
        String jsonBody = gson.toJson(payload);
        
        // Log payload details (truncated for very long comments)
        if (jsonBody.length() > 1000) {
            logger.debug("JSON payload preview (first 500 chars): {}", jsonBody.substring(0, 500) + "...[truncated " + (jsonBody.length() - 500) + " chars]");
        } else {
            logger.debug("JSON payload: {}", jsonBody);
        }
        
        // Check for potentially problematic characters
        if (commentBody.contains("\u0000") || commentBody.contains("\u001F")) {
            logger.warn("Comment contains control characters that may cause issues");
        }
        
        RequestBody body = RequestBody.create(
            jsonBody,
            MediaType.parse("application/json; charset=utf-8")
        );
        
        Request request = createRequestBuilder(url)
            .post(body)
            .header("Content-Type", "application/json; charset=utf-8")
            .build();
            
        logger.debug("Request URL: {}", url);
        logger.debug("Request headers: Authorization=Bearer [REDACTED], Accept={}, Content-Type={}", 
            request.header("Accept"), request.header("Content-Type"));
        
        try (Response response = client.newCall(request).execute()) {
            // Always read the response body first
            String responseBody = "";
            if (response.body() != null) {
                responseBody = response.body().string();
            }
            
            logger.debug("GitHub API response: code={}, message='{}', body_length={}", 
                response.code(), response.message(), responseBody.length());
            
            if (!response.isSuccessful()) {
                // Log detailed error information
                logger.error("GitHub API request failed:");
                logger.error("  URL: {}", url);
                logger.error("  Request body length: {} chars", jsonBody.length());
                logger.error("  Response code: {}", response.code());
                logger.error("  Response message: '{}'", response.message());
                logger.error("  Response headers: {}", response.headers());
                
                if (!responseBody.isEmpty()) {
                    logger.error("  Response body: {}", responseBody.length() > 1000 ? 
                        responseBody.substring(0, 1000) + "...[truncated]" : responseBody);
                } else {
                    logger.error("  Response body: [empty]");
                }
                
                // Include response details in exception
                throw new IOException(String.format(
                    "GitHub API request failed: %d %s. Response: %s", 
                    response.code(), 
                    response.message(),
                    responseBody.isEmpty() ? "[empty]" : responseBody
                ));
            }
            
            logger.info("Successfully posted comment to GitHub: {}/{} issue #{}", owner, repo, issueNumber);
            return responseBody;
        }
    }
}
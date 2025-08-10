package orca.github;

import okhttp3.*;
import com.google.gson.JsonObject;

import java.io.IOException;

public class PullRequestManager {
    private static final String API_BASE = "https://api.github.com";
    private final OkHttpClient client;
    private final GitHubFacade gitHubFacade;

    public PullRequestManager(GitHubFacade gitHubFacade) {
        this.gitHubFacade = gitHubFacade;
        this.client = new OkHttpClient();
    }

    public String createPullRequest(String owner, String repo, String headBranch, String baseBranch, String title, String body) throws IOException {
        String url = String.format("%s/repos/%s/%s/pulls", API_BASE, owner, repo);
        JsonObject prJson = new JsonObject();
        prJson.addProperty("title", title);
        prJson.addProperty("head", headBranch);
        prJson.addProperty("base", baseBranch);
        prJson.addProperty("body", body);

        RequestBody requestBody = RequestBody.create(prJson.toString(), MediaType.parse("application/json"));
        Request request = new Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + gitHubFacade.getToken())
            .header("Accept", "application/vnd.github.v3+json")
            .post(requestBody)
            .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful())
                throw new IOException("Failed to create PR: " + response);
            return response.body().string();
        }
    }
}
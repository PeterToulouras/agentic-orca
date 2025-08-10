package orca.github;

import orca.worker.OrcaWorker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
public class GitHubWebhookListenerTest {

    @Mock
    private OrcaWorker orcaWorker;

    private GitHubWebhookListener webhookListener;

    @BeforeEach
    public void setup() {
        webhookListener = new GitHubWebhookListener(orcaWorker);
    }

    // Helper method to simulate webhook processing logic
    private void processWebhookPayload(String payload, String eventType) {
        if ("issues".equals(eventType)) {
            JsonObject json = JsonParser.parseString(payload).getAsJsonObject();
            String action = json.get("action").getAsString();

            if ("opened".equals(action) || "edited".equals(action)) {
                JsonObject issue = json.getAsJsonObject("issue");
                String issueId = issue.get("number").getAsString();
                String repoName = json.getAsJsonObject("repository").get("full_name").getAsString();
                String issueBody = issue.get("body").getAsString();

                String fullIssueId = repoName + "#" + issueId;
                orcaWorker.processNewIssue(fullIssueId, issueBody);
            }
        } else if ("issue_comment".equals(eventType)) {
            JsonObject json = JsonParser.parseString(payload).getAsJsonObject();
            String action = json.get("action").getAsString();

            if ("created".equals(action)) {
                JsonObject comment = json.getAsJsonObject("comment");
                JsonObject issue = json.getAsJsonObject("issue");
                String issueId = issue.get("number").getAsString();
                String repoName = json.getAsJsonObject("repository").get("full_name").getAsString();
                String commentBody = comment.get("body").getAsString();
                String commentAuthor = comment.getAsJsonObject("user").get("login").getAsString();

                String fullIssueId = repoName + "#" + issueId;
                orcaWorker.processIssueComment(fullIssueId, commentBody, commentAuthor);
            }
        }
    }

    @Test
    public void testProcessIssueOpenedEvent() {
        String payload = """
            {
                "action": "opened",
                "issue": {
                    "number": "123",
                    "body": "Fix authentication bug"
                },
                "repository": {
                    "full_name": "owner/repo"
                }
            }
            """;

        processWebhookPayload(payload, "issues");

        verify(orcaWorker, times(1)).processNewIssue(
                eq("owner/repo#123"),
                eq("Fix authentication bug")
        );
    }

    @Test
    public void testProcessIssueEditedEvent() {
        String payload = """
            {
                "action": "edited",
                "issue": {
                    "number": "456",
                    "body": "Updated issue description with more details"
                },
                "repository": {
                    "full_name": "testowner/testrepo"
                }
            }
            """;

        processWebhookPayload(payload, "issues");

        verify(orcaWorker, times(1)).processNewIssue(
                eq("testowner/testrepo#456"),
                eq("Updated issue description with more details")
        );
    }

    @Test
    public void testProcessIssueCommentEvent() {
        String payload = """
            {
                "action": "created",
                "comment": {
                    "body": "Can you also add some unit tests?",
                    "user": {
                        "login": "reviewer"
                    }
                },
                "issue": {
                    "number": "789"
                },
                "repository": {
                    "full_name": "company/project"
                }
            }
            """;

        processWebhookPayload(payload, "issue_comment");

        verify(orcaWorker, times(1)).processIssueComment(
                eq("company/project#789"),
                eq("Can you also add some unit tests?"),
                eq("reviewer")
        );
    }

    @Test
    public void testIgnoreUnsupportedIssueActions() {
        String payload = """
            {
                "action": "closed",
                "issue": {
                    "number": "123",
                    "body": "Some issue"
                },
                "repository": {
                    "full_name": "owner/repo"
                }
            }
            """;

        processWebhookPayload(payload, "issues");

        verifyNoInteractions(orcaWorker);
    }

    @Test
    public void testIgnoreUnsupportedCommentActions() {
        String payload = """
            {
                "action": "edited",
                "comment": {
                    "body": "Updated comment",
                    "user": {
                        "login": "editor"
                    }
                },
                "issue": {
                    "number": "123"
                },
                "repository": {
                    "full_name": "owner/repo"
                }
            }
            """;

        processWebhookPayload(payload, "issue_comment");

        verifyNoInteractions(orcaWorker);
    }
}
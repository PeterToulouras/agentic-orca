package orca.worker;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Manages mapping between GitHub issue IDs and Claude session IDs.
 * Currently in-memory, can be extended to use persistent storage.
 */
public class SessionManager {

    private final Map<String, String> issueToSession = new ConcurrentHashMap<>();

    /**
     * Associates a GitHub issue ID with a Claude session ID.
     * @param issueId the GitHub issue ID (e.g. "owner/repo#123")
     * @param sessionId the Claude session ID
     */
    public void createOrUpdateSession(String issueId, String sessionId) {
        if (sessionId != null) {
            issueToSession.put(issueId, sessionId);
        } else {
            issueToSession.remove(issueId);
        }
    }

    /**
     * Gets the Claude session ID for the given GitHub issue ID.
     * @param issueId the GitHub issue ID
     * @return an Optional containing the session ID, or empty if none exists
     */
    public Optional<String> getSession(String issueId) {
        return Optional.ofNullable(issueToSession.get(issueId));
    }

    /**
     * Removes the session for a given GitHub issue ID (e.g. when issue is closed).
     * @param issueId the GitHub issue ID
     */
    public void removeSession(String issueId) {
        issueToSession.remove(issueId);
    }
}

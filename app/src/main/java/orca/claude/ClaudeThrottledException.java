package orca.claude;

import java.io.IOException;

/**
 * Exception thrown when Claude API is being throttled or rate limited.
 * This is used to distinguish throttling errors from other Claude API errors
 * to prevent posting error comments to GitHub issues during throttling.
 */
public class ClaudeThrottledException extends IOException {
    
    public ClaudeThrottledException(String message) {
        super(message);
    }
}
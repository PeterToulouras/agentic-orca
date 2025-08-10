package orca.template;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class IssueArgumentParserTest {

    private IssueArgumentParser parser;

    @BeforeEach
    public void setUp() {
        parser = new IssueArgumentParser();
    }

    @Test
    public void testParseStructuredIssue() {
        String issueBody = """
            ## Task Type
            **Type:** feature
            
            ## Description
            Fix the authentication bug in the user login system. Users are unable to log in with valid credentials.
            
            ## Target Files/Directories
            **Files:** src/auth/, src/login/LoginService.java
            
            ## Requirements
            **Requirements:**
            - Fix the credential validation logic
            - Add proper error handling
            - Ensure session management works correctly
            - Add unit tests for the authentication flow
            
            ## Priority
            **Priority:** high
            """;

        Map<String, String> arguments = parser.parseArguments(issueBody);

        assertEquals("feature", arguments.get("TASK_TYPE"));
        assertEquals("Fix the authentication bug in the user login system. Users are unable to log in with valid credentials.", arguments.get("DESCRIPTION"));
        assertEquals("src/auth/, src/login/LoginService.java", arguments.get("TARGET_FILES"));
        assertEquals("high", arguments.get("PRIORITY"));
        assertTrue(arguments.get("REQUIREMENTS").contains("Fix the credential validation logic"));
        assertTrue(arguments.get("REQUIREMENTS").contains("Add unit tests for the authentication flow"));
    }

    @Test
    public void testParseSectionBasedIssue() {
        String issueBody = """
            ## Description
            This is a bug fix for the login system.
            
            ## Additional Context
            The issue started after the recent security update.
            """;

        Map<String, String> arguments = parser.parseArguments(issueBody);

        assertEquals("This is a bug fix for the login system.", arguments.get("DESCRIPTION"));
        assertEquals("The issue started after the recent security update.", arguments.get("ADDITIONAL_CONTEXT"));
        assertEquals("general", arguments.get("TASK_TYPE")); // Default value
        assertEquals("medium", arguments.get("PRIORITY")); // Default value
    }

    @Test
    public void testParseMinimalIssue() {
        String issueBody = "Just a simple description without any structure.";

        Map<String, String> arguments = parser.parseArguments(issueBody);

        assertEquals("general", arguments.get("TASK_TYPE")); // Default
        assertEquals("medium", arguments.get("PRIORITY")); // Default
        assertEquals("No description provided", arguments.get("DESCRIPTION")); // Default (no structured description found)
    }

    @Test
    public void testParseEmptyIssue() {
        Map<String, String> arguments = parser.parseArguments("");

        assertEquals("general", arguments.get("TASK_TYPE"));
        assertEquals("medium", arguments.get("PRIORITY"));
        assertEquals("No description provided", arguments.get("DESCRIPTION"));
    }

    @Test
    public void testParseNullIssue() {
        Map<String, String> arguments = parser.parseArguments(null);

        assertEquals("general", arguments.get("TASK_TYPE"));
        assertEquals("medium", arguments.get("PRIORITY"));
        assertEquals("No description provided", arguments.get("DESCRIPTION"));
    }

    @Test
    public void testValidateArguments() {
        Map<String, String> validArgs = Map.of(
            "DESCRIPTION", "Valid description",
            "TASK_TYPE", "feature"
        );
        assertTrue(parser.validateArguments(validArgs));

        Map<String, String> invalidArgs = Map.of(
            "TASK_TYPE", "feature"
        );
        assertFalse(parser.validateArguments(invalidArgs));

        Map<String, String> emptyDescriptionArgs = Map.of(
            "DESCRIPTION", "",
            "TASK_TYPE", "feature"
        );
        assertFalse(parser.validateArguments(emptyDescriptionArgs));
    }

    @Test
    public void testCleanupHtmlComments() {
        String issueBody = """
            ## Description
            <!-- This is a comment -->
            This is the actual description.
            <!-- Another comment -->
            
            ## Requirements
            <!-- Choose one: bug_fix, feature, refactor -->
            **Requirements:**
            - Implement feature X
            - Add tests
            """;

        Map<String, String> arguments = parser.parseArguments(issueBody);

        assertEquals("This is the actual description.", arguments.get("DESCRIPTION"));
        assertFalse(arguments.get("REQUIREMENTS").contains("<!-- Choose one"));
        assertTrue(arguments.get("REQUIREMENTS").contains("Implement feature X"));
    }
}
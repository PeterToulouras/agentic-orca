package orca.template;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class TemplateEngineTest {

    private TemplateEngine templateEngine;

    @BeforeEach
    public void setUp() {
        templateEngine = new TemplateEngine();
    }

    @Test
    public void testSimpleVariableSubstitution() {
        String template = "Hello {{NAME}}, welcome to {{PROJECT}}!";
        Map<String, String> arguments = Map.of(
            "NAME", "Alice",
            "PROJECT", "Agentic Orca"
        );

        String result = templateEngine.processTemplate(template, arguments);
        assertEquals("Hello Alice, welcome to Agentic Orca!", result);
    }

    @Test
    public void testConditionalSections() {
        String template = """
            Task: {{TASK_TYPE}}
            {{#TARGET_FILES}}
            Focus on: {{TARGET_FILES}}
            {{/TARGET_FILES}}
            {{^TARGET_FILES}}
            Analyze the entire codebase.
            {{/TARGET_FILES}}
            """;

        // Test with TARGET_FILES present
        Map<String, String> withFiles = Map.of(
            "TASK_TYPE", "feature",
            "TARGET_FILES", "src/auth/"
        );

        String result1 = templateEngine.processTemplate(template, withFiles);
        assertTrue(result1.contains("Focus on: src/auth/"));
        assertFalse(result1.contains("Analyze the entire codebase"));

        // Test with TARGET_FILES absent
        Map<String, String> withoutFiles = Map.of(
            "TASK_TYPE", "feature"
        );

        String result2 = templateEngine.processTemplate(template, withoutFiles);
        assertFalse(result2.contains("Focus on:"));
        assertTrue(result2.contains("Analyze the entire codebase"));
    }

    @Test
    public void testInvertedSections() {
        String template = """
            {{^MISSING_VAR}}
            This should appear when MISSING_VAR is not set.
            {{/MISSING_VAR}}
            {{#PRESENT_VAR}}
            This should appear when PRESENT_VAR is set: {{PRESENT_VAR}}
            {{/PRESENT_VAR}}
            """;

        Map<String, String> arguments = Map.of("PRESENT_VAR", "value");

        String result = templateEngine.processTemplate(template, arguments);
        assertTrue(result.contains("This should appear when MISSING_VAR is not set"));
        assertTrue(result.contains("This should appear when PRESENT_VAR is set: value"));
    }

    @Test
    public void testEmptyVariableHandling() {
        String template = """
            {{#EMPTY_VAR}}
            This should not appear.
            {{/EMPTY_VAR}}
            {{^EMPTY_VAR}}
            This should appear for empty variable.
            {{/EMPTY_VAR}}
            """;

        Map<String, String> arguments = Map.of("EMPTY_VAR", "");

        String result = templateEngine.processTemplate(template, arguments);
        assertFalse(result.contains("This should not appear"));
        assertTrue(result.contains("This should appear for empty variable"));
    }

    @Test
    public void testMissingVariableSubstitution() {
        String template = "Hello {{MISSING_NAME}}, your score is {{MISSING_SCORE}}.";
        Map<String, String> arguments = Map.of("OTHER_VAR", "value");

        String result = templateEngine.processTemplate(template, arguments);
        assertEquals("Hello , your score is .", result);
    }

    @Test
    public void testGetTemplatePathForTaskType() {
        assertEquals("templates/bug-fix-prompt.md", templateEngine.getTemplatePathForTaskType("bug_fix"));
        assertEquals("templates/bug-fix-prompt.md", templateEngine.getTemplatePathForTaskType("bug"));
        assertEquals("templates/feature-prompt.md", templateEngine.getTemplatePathForTaskType("feature"));
        assertEquals("templates/feature-prompt.md", templateEngine.getTemplatePathForTaskType("enhancement"));
        assertEquals("templates/system-prompt-template.md", templateEngine.getTemplatePathForTaskType("general"));
        assertEquals("templates/system-prompt-template.md", templateEngine.getTemplatePathForTaskType("unknown"));
        assertEquals("templates/system-prompt-template.md", templateEngine.getTemplatePathForTaskType(null));
    }

    @Test
    public void testComplexTemplate() {
        String template = """
            # Task: {{TASK_TYPE}}
            
            ## Description
            {{DESCRIPTION}}
            
            {{#TARGET_FILES}}
            ## Target Files
            Work on: {{TARGET_FILES}}
            {{/TARGET_FILES}}
            
            {{#REQUIREMENTS}}
            ## Requirements
            {{REQUIREMENTS}}
            {{/REQUIREMENTS}}
            
            {{^REQUIREMENTS}}
            ## Requirements
            No specific requirements provided.
            {{/REQUIREMENTS}}
            
            Priority: {{PRIORITY}}
            """;

        Map<String, String> arguments = Map.of(
            "TASK_TYPE", "feature",
            "DESCRIPTION", "Add new authentication system",
            "TARGET_FILES", "src/auth/",
            "PRIORITY", "high"
        );

        String result = templateEngine.processTemplate(template, arguments);
        
        assertTrue(result.contains("# Task: feature"));
        assertTrue(result.contains("Add new authentication system"));
        assertTrue(result.contains("Work on: src/auth/"));
        assertTrue(result.contains("Priority: high"));
        assertTrue(result.contains("No specific requirements provided"));
        assertFalse(result.contains("{{"));
    }

    @Test
    public void testLoadTemplate() {
        assertThrows(IOException.class, () -> {
            templateEngine.loadTemplate("nonexistent/template.md");
        });
        
        // Test loading an actual template (this will fail until we have real templates in test resources)
        // For now, just verify the method works with the expected exception
    }

    @Test
    public void testSpecialCharactersInVariables() {
        String template = "Code: {{CODE_SNIPPET}}";
        Map<String, String> arguments = Map.of(
            "CODE_SNIPPET", "if (x == null) { return \"null\"; }"
        );

        String result = templateEngine.processTemplate(template, arguments);
        assertTrue(result.contains("if (x == null) { return \"null\"; }"));
    }
}
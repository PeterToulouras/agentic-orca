package orca.template;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Simple template engine that supports Mustache-like syntax for variable substitution.
 * Supports both simple variables {{VAR}} and conditional sections {{#VAR}}...{{/VAR}}.
 */
public class TemplateEngine {
    
    private static final Logger logger = LoggerFactory.getLogger(TemplateEngine.class);
    
    // Pattern for simple variable substitution: {{VARIABLE}}
    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\{\\{([A-Z_]+)\\}\\}");
    
    // Pattern for conditional sections: {{#VARIABLE}}...{{/VARIABLE}}
    private static final Pattern CONDITIONAL_PATTERN = Pattern.compile("\\{\\{#([A-Z_]+)\\}\\}([\\s\\S]*?)\\{\\{/\\1\\}\\}");
    
    // Pattern for inverted sections: {{^VARIABLE}}...{{/VARIABLE}}
    private static final Pattern INVERTED_PATTERN = Pattern.compile("\\{\\{\\^([A-Z_]+)\\}\\}([\\s\\S]*?)\\{\\{/\\1\\}\\}");
    
    /**
     * Loads a template from the resources directory.
     */
    public String loadTemplate(String templatePath) throws IOException {
        logger.debug("Loading template from: {}", templatePath);
        
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(templatePath)) {
            if (inputStream == null) {
                throw new IOException("Template not found: " + templatePath);
            }
            
            String template = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            logger.info("Loaded template: {} ({} characters)", templatePath, template.length());
            return template;
        }
    }
    
    /**
     * Processes a template by substituting variables and handling conditional sections.
     */
    public String processTemplate(String template, Map<String, String> arguments) {
        logger.debug("Processing template with {} arguments", arguments.size());
        
        String result = template;
        
        // Process conditional sections first ({{#VAR}}...{{/VAR}})
        result = processConditionalSections(result, arguments);
        
        // Process inverted sections ({{^VAR}}...{{/VAR}})
        result = processInvertedSections(result, arguments);
        
        // Process simple variable substitutions ({{VAR}})
        result = processVariableSubstitutions(result, arguments);
        
        logger.debug("Template processing complete, result length: {} characters", result.length());
        return result;
    }
    
    /**
     * Processes conditional sections that show content when a variable has a value.
     */
    private String processConditionalSections(String template, Map<String, String> arguments) {
        Matcher matcher = CONDITIONAL_PATTERN.matcher(template);
        StringBuffer result = new StringBuffer();
        
        while (matcher.find()) {
            String variableName = matcher.group(1);
            String sectionContent = matcher.group(2);
            
            // Include section if variable exists and is not empty
            if (arguments.containsKey(variableName) && !arguments.get(variableName).trim().isEmpty()) {
                // Process variables within the section content
                String processedContent = processVariableSubstitutions(sectionContent, arguments);
                matcher.appendReplacement(result, Matcher.quoteReplacement(processedContent));
                logger.debug("Included conditional section for: {}", variableName);
            } else {
                // Remove the entire section
                matcher.appendReplacement(result, "");
                logger.debug("Excluded conditional section for: {}", variableName);
            }
        }
        matcher.appendTail(result);
        
        return result.toString();
    }
    
    /**
     * Processes inverted sections that show content when a variable is missing or empty.
     */
    private String processInvertedSections(String template, Map<String, String> arguments) {
        Matcher matcher = INVERTED_PATTERN.matcher(template);
        StringBuffer result = new StringBuffer();
        
        while (matcher.find()) {
            String variableName = matcher.group(1);
            String sectionContent = matcher.group(2);
            
            // Include section if variable doesn't exist or is empty
            if (!arguments.containsKey(variableName) || arguments.get(variableName).trim().isEmpty()) {
                // Process variables within the section content
                String processedContent = processVariableSubstitutions(sectionContent, arguments);
                matcher.appendReplacement(result, Matcher.quoteReplacement(processedContent));
                logger.debug("Included inverted section for: {}", variableName);
            } else {
                // Remove the entire section
                matcher.appendReplacement(result, "");
                logger.debug("Excluded inverted section for: {}", variableName);
            }
        }
        matcher.appendTail(result);
        
        return result.toString();
    }
    
    /**
     * Processes simple variable substitutions.
     */
    private String processVariableSubstitutions(String template, Map<String, String> arguments) {
        Matcher matcher = VARIABLE_PATTERN.matcher(template);
        StringBuffer result = new StringBuffer();
        
        while (matcher.find()) {
            String variableName = matcher.group(1);
            String value = arguments.getOrDefault(variableName, "");
            
            // Escape special regex characters in the replacement
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
            logger.debug("Substituted variable {}: {} characters", variableName, value.length());
        }
        matcher.appendTail(result);
        
        return result.toString();
    }
    
    /**
     * Gets the appropriate template path based on task type.
     */
    public String getTemplatePathForTaskType(String taskType) {
        if (taskType == null) {
            taskType = "general";
        }
        
        String templatePath;
        switch (taskType.toLowerCase()) {
            case "bug_fix":
            case "bug":
                templatePath = "templates/bug-fix-prompt.md";
                break;
            case "feature":
            case "enhancement":
                templatePath = "templates/feature-prompt.md";
                break;
            default:
                templatePath = "templates/system-prompt-template.md";
                break;
        }
        
        logger.debug("Selected template for task type '{}': {}", taskType, templatePath);
        return templatePath;
    }
}
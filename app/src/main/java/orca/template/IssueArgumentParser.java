package orca.template;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses structured arguments from GitHub issue bodies using predefined patterns.
 * Supports both Markdown-style structured sections and key-value pairs.
 */
public class IssueArgumentParser {
    
    private static final Logger logger = LoggerFactory.getLogger(IssueArgumentParser.class);
    
    // Patterns for extracting structured data from issue body
    private static final Pattern TYPE_PATTERN = Pattern.compile("\\*\\*Type:\\*\\*\\s*([^\\n]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FILES_PATTERN = Pattern.compile("\\*\\*Files:\\*\\*\\s*([^\\n]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PRIORITY_PATTERN = Pattern.compile("\\*\\*Priority:\\*\\*\\s*([^\\n]+)", Pattern.CASE_INSENSITIVE);
    
    // Patterns for multi-line sections
    private static final Pattern REQUIREMENTS_PATTERN = Pattern.compile("\\*\\*Requirements:\\*\\*\\s*([\\s\\S]*?)(?=\\*\\*|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern TESTING_PATTERN = Pattern.compile("\\*\\*Testing:\\*\\*\\s*([\\s\\S]*?)(?=\\*\\*|$)", Pattern.CASE_INSENSITIVE);
    
    // Alternative patterns for section headers
    private static final Pattern SECTION_PATTERN = Pattern.compile("##\\s+([^\\n]+)\\s*\\n([\\s\\S]*?)(?=##|$)");
    
    /**
     * Parses a GitHub issue body and extracts structured arguments.
     * 
     * @param issueBody The raw issue body text
     * @return Map of extracted arguments
     */
    public Map<String, String> parseArguments(String issueBody) {
        logger.debug("Parsing arguments from issue body, length: {} characters", issueBody != null ? issueBody.length() : 0);
        
        Map<String, String> arguments = new HashMap<>();
        
        if (issueBody == null || issueBody.trim().isEmpty()) {
            logger.warn("Issue body is null or empty, returning default arguments");
            setDefaults(arguments);
            return arguments;
        }
        
        // Extract single-line values
        extractSingleLineValue(issueBody, TYPE_PATTERN, "TASK_TYPE", arguments);
        extractSingleLineValue(issueBody, FILES_PATTERN, "TARGET_FILES", arguments);
        extractSingleLineValue(issueBody, PRIORITY_PATTERN, "PRIORITY", arguments);
        
        // Extract multi-line sections
        extractMultiLineValue(issueBody, REQUIREMENTS_PATTERN, "REQUIREMENTS", arguments);
        extractMultiLineValue(issueBody, TESTING_PATTERN, "TEST_INSTRUCTIONS", arguments);
        
        // Extract section-based content
        extractSections(issueBody, arguments);
        
        // Set defaults for missing values
        setDefaults(arguments);
        
        logger.info("Extracted {} arguments from issue body", arguments.size());
        logger.debug("Parsed arguments: {}", arguments.keySet());
        
        return arguments;
    }
    
    /**
     * Extracts a single line value using the provided pattern.
     */
    private void extractSingleLineValue(String text, Pattern pattern, String key, Map<String, String> arguments) {
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            String value = matcher.group(1).trim();
            arguments.put(key, value);
            logger.debug("Extracted {}: {}", key, value);
        }
    }
    
    /**
     * Extracts a multi-line value using the provided pattern.
     */
    private void extractMultiLineValue(String text, Pattern pattern, String key, Map<String, String> arguments) {
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            String value = matcher.group(1).trim();
            // Clean up the extracted text
            value = cleanupMultiLineValue(value);
            arguments.put(key, value);
            logger.debug("Extracted {}: {} characters", key, value.length());
        }
    }
    
    /**
     * Extracts content from Markdown sections (## headers).
     */
    private void extractSections(String text, Map<String, String> arguments) {
        Matcher matcher = SECTION_PATTERN.matcher(text);
        while (matcher.find()) {
            String sectionTitle = matcher.group(1).trim().toLowerCase();
            String sectionContent = matcher.group(2).trim();
            
            // Map section titles to argument keys
            switch (sectionTitle) {
                case "description":
                    arguments.put("DESCRIPTION", cleanupMultiLineValue(sectionContent));
                    break;
                case "additional context":
                case "context":
                    arguments.put("ADDITIONAL_CONTEXT", cleanupMultiLineValue(sectionContent));
                    break;
                case "requirements":
                    if (!arguments.containsKey("REQUIREMENTS")) {
                        arguments.put("REQUIREMENTS", cleanupMultiLineValue(sectionContent));
                    }
                    break;
                case "test instructions":
                case "testing":
                    if (!arguments.containsKey("TEST_INSTRUCTIONS")) {
                        arguments.put("TEST_INSTRUCTIONS", cleanupMultiLineValue(sectionContent));
                    }
                    break;
            }
        }
    }
    
    /**
     * Cleans up multi-line values by removing comments and excess whitespace.
     */
    private String cleanupMultiLineValue(String value) {
        if (value == null) return "";
        
        // Remove HTML comments
        value = value.replaceAll("<!--[\\s\\S]*?-->", "");
        
        // Remove leading/trailing whitespace from each line and rejoin
        String[] lines = value.split("\\n");
        StringBuilder cleaned = new StringBuilder();
        for (String line : lines) {
            String trimmedLine = line.trim();
            if (!trimmedLine.isEmpty()) {
                cleaned.append(trimmedLine).append("\n");
            }
        }
        
        return cleaned.toString().trim();
    }
    
    /**
     * Sets default values for missing arguments.
     */
    private void setDefaults(Map<String, String> arguments) {
        arguments.putIfAbsent("TASK_TYPE", "general");
        arguments.putIfAbsent("PRIORITY", "medium");
        arguments.putIfAbsent("DESCRIPTION", "No description provided");
        
        logger.debug("Applied defaults for missing arguments");
    }
    
    /**
     * Validates that required arguments are present.
     */
    public boolean validateArguments(Map<String, String> arguments) {
        boolean isValid = arguments.containsKey("DESCRIPTION") && !arguments.get("DESCRIPTION").isEmpty();
        
        if (!isValid) {
            logger.warn("Arguments validation failed - missing required DESCRIPTION");
        }
        
        return isValid;
    }
}
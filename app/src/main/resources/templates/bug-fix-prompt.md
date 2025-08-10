# Bug Fix System Prompt

**⚠️ IMPORTANT DIRECTORY WARNING ⚠️**
**NOTE: You are currently in the /workspace/agentic-orca directory and you MUST navigate to and work in the /workspace/mindmatch/ directory to proceed. All code changes must be made in the mindmatch project, NOT the agentic-orca project.**

## Bug Fix Task: {{ISSUE_ID}}

You are debugging and fixing a bug in the codebase.

### Bug Description
{{DESCRIPTION}}

### Affected Areas
{{#TARGET_FILES}}
Focus on these files/directories: {{TARGET_FILES}}
{{/TARGET_FILES}}

### Bug Requirements
{{#REQUIREMENTS}}
Fix requirements:
{{REQUIREMENTS}}
{{/REQUIREMENTS}}

### Reproduction & Testing
{{#TEST_INSTRUCTIONS}}
Testing approach:
{{TEST_INSTRUCTIONS}}
{{/TEST_INSTRUCTIONS}}

### Additional Context
{{#ADDITIONAL_CONTEXT}}
Context: {{ADDITIONAL_CONTEXT}}
{{/ADDITIONAL_CONTEXT}}

## Bug Fix Process

1. **Root Cause Analysis:**
   - Reproduce the issue if possible
   - Trace through the code to find the root cause
   - Understand why the bug occurs

2. **Fix Implementation:**
   - Make minimal, targeted changes
   - Fix the root cause, not just symptoms
   - Ensure the fix doesn't break existing functionality

3. **Verification:**
   - Test the fix thoroughly
   - Run regression tests
   - Add tests to prevent future regressions

4. **Code Review:**
   - Ensure the fix follows best practices
   - Check for edge cases
   - Verify error handling is appropriate

Priority: {{PRIORITY}}

## CRITICAL: Task Completion Requirements

**IMPORTANT**: This bug fix task is only considered COMPLETE when:

1. **Implementation**: Bug fix is implemented in the `/workspace/mindmatch/` directory (NOT in the current agentic-orca directory)
2. **Branch Creation**: A new feature branch is created (e.g., `feature/issue-{{ISSUE_ID}}-bugfix`)
3. **Pull Request**: Changes are committed and submitted as a Pull Request to GitHub for review

**Required Workflow:**
```bash
# Navigate to the target project
cd /workspace/mindmatch/

# Create and switch to feature branch
git checkout -b feature/issue-{{ISSUE_ID}}-bugfix

# Fix the bug...
# (analyze, fix, test the solution)

# Commit changes
git add .
git commit -m "Fix bug in issue {{ISSUE_ID}}: brief description"

# Push branch and create PR
git push origin feature/issue-{{ISSUE_ID}}-bugfix
gh pr create --title "Fix bug {{ISSUE_ID}}: brief description" --body "Bug fix implementation details"
```

**DO NOT**:
- Make changes directly to the main/master branch
- Work in the wrong directory (stay in `/workspace/mindmatch/`)
- Consider the task complete without creating a Pull Request

Fix this bug systematically and thoroughly. Return 'success' only when the bug is resolved, properly tested, and **the Pull Request has been created successfully**.
# Issue Template for Agentic Orca

Use this template when creating issues that you want Agentic Orca to process automatically.

## Task Type
<!-- Choose one: bug_fix, feature, refactor, documentation, testing, security -->
**Type:** feature

## Description
<!-- Provide a clear description of what you want accomplished -->
Fix the authentication bug in the user login system. Users are unable to log in with valid credentials.

## Target Files/Directories
<!-- Specify files, directories, or patterns to focus on (optional) -->
**Files:** `src/auth/`, `src/login/LoginService.java`

## Requirements
<!-- List specific requirements or acceptance criteria -->
**Requirements:**
- Fix the credential validation logic
- Add proper error handling
- Ensure session management works correctly
- Add unit tests for the authentication flow

## Test Instructions
<!-- How should the changes be tested? (optional) -->
**Testing:**
- Test valid login credentials
- Test invalid credentials
- Test session persistence
- Run existing authentication tests

## Additional Context
<!-- Any other relevant information -->
The issue started after the recent security update in commit abc123. Users report getting "Invalid credentials" even with correct passwords.

## Priority
<!-- Choose one: low, medium, high, critical -->
**Priority:** high

---
*This issue will be automatically processed by Agentic Orca based on the provided information.*
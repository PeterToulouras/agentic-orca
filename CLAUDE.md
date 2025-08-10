# Agentic Orca - GitHub Issue Processing Service

## Overview

NOTE: You are currently in the /workspace/agentic-orca directory and you MUST BE in /workspace/mindmatch/ directory to proceed

Agentic Orca is a GitHub webhook service that automatically processes GitHub issues by integrating with Claude Code CLI to analyze code, apply patches, run tests, and create/update pull requests. The service maintains conversation context across interactions through session management.

## Architecture

### Core Components

- **GitHubWebhookListener**: HTTP server listening on port 8080 for GitHub webhook events
- **OrcaWorker**: Main orchestration component that coordinates between GitHub, Claude, and testing
- **SessionManager**: Manages mapping between GitHub issue IDs and Claude session IDs for conversation continuity
- **ClaudeCodeFacade**: Interface to local Claude Code CLI
- **GitHubFacade**: GitHub API client for reading issues and posting comments
- **PullRequestManager**: Handles creation and management of pull requests
- **DockerTestRunner**: Runs unit tests in isolated Docker containers

### Dependency Injection

Uses Dagger 2 for dependency injection with:

- `OrcaComponent`: Main component interface
- `OrcaModule`: Provides singleton instances of all services

### Current Workflow

1. **Issue Events**: GitHub sends webhook when issue is opened/edited

   - Creates or updates Claude session for issue ID (format: `owner/repo#number`)
   - Sends issue context to Claude Code CLI
   - Posts success/failure status comment back to GitHub

2. **Comment Events**: GitHub sends webhook when comment is created on issue

   - Retrieves existing Claude session for the issue
   - Sends comment with author context to Claude Code CLI
   - Posts Claude's full response as formatted GitHub comment
   - Maintains conversation continuity across multiple comments

3. **Session Management**: Maintains conversation context across all interactions with the same issue

### Task Completion Criteria

**IMPORTANT**: A task is only considered **complete** when the proposed changes have been:

1. **Implemented** in the target codebase (`/workspace/mindmatch/` directory)
2. **Committed** to a new feature branch (not `main`/`master`)  
3. **Submitted** as a **Pull Request** to GitHub for review and approval

The workflow should follow this pattern:
- Create a new branch: `git checkout -b feature/issue-{number}-description`
- Make the necessary code changes
- Commit changes with descriptive messages
- Push branch to GitHub: `git push origin feature/issue-{number}-description`
- Create Pull Request via GitHub API or CLI
- Post confirmation comment with PR link back to the original issue

**Note**: Direct commits to the main branch are NOT considered task completion. All changes must go through the Pull Request review process.

## Configuration

### Environment Variables

The application loads configuration from environment variables, with support for `.env` files:

- **GITHUB_TOKEN**: GitHub Personal Access Token (required)
  - Generate at: https://github.com/settings/tokens
  - Required scopes: `repo`, `write:discussion`
- **CLAUDE_CLI_PATH**: Path to Claude Code executable (optional, defaults to `claude`)
- **SERVER_PORT**: HTTP server port (optional, defaults to `8080`)

### Setup Instructions

1. Copy `.env.example` to `.env`
2. Fill in your GitHub Personal Access Token
3. Adjust other settings as needed

```bash
cp .env.example .env
# Edit .env with your actual values
```

### Security

- `.env` file is automatically ignored by git
- GitHub token is masked in console output
- Application validates required environment variables on startup

### Dependencies

```gradle
// Core dependencies
implementation("com.google.dagger:dagger:2.47")
implementation("com.squareup.okhttp3:okhttp:4.11.0")
implementation("com.google.code.gson:gson:2.10.1")
implementation("com.sparkjava:spark-core:2.9.4")
implementation("org.projectlombok:lombok:1.18.30")
implementation("io.github.cdimascio:dotenv-java:3.0.0")

// Testing
testImplementation("org.mockito:mockito-core:5.5.0")
testImplementation("org.mockito:mockito-junit-jupiter:5.5.0")
testImplementation("com.squareup.okhttp3:mockwebserver:4.11.0")
```

## File Structure

```
app/src/main/java/orca/
├── cli/Main.java                    # Application entry point
├── claude/ClaudeCodeFacade.java     # Claude CLI interface
├── dagger/
│   ├── component/OrcaComponent.java # DI component
│   └── module/OrcaModule.java       # DI module
├── docker/DockerTestRunner.java     # Docker test execution
├── github/
│   ├── GitHubFacade.java           # GitHub API client
│   ├── GitHubWebhookListener.java   # Webhook server
│   └── PullRequestManager.java      # PR management
└── worker/
    ├── OrcaWorker.java             # Main orchestration
    └── SessionManager.java         # Session state management
```

## Current Limitations & Future Enhancements

### Current Event Support

- ✅ Issue opened events
- ✅ Issue edited events
- ✅ Issue comments (enables continuous conversation)

### Recently Added Features

1. **Issue Comment Support**: Full support for processing comments on issues to maintain conversation flow
   - Listens for `issue_comment` webhook events with `created` action
   - Maintains session continuity across comment interactions
   - Posts Claude's full response as formatted GitHub comments
   - Includes error handling and response truncation for long responses

### Planned Enhancements

1. **Enhanced Session Management**: More robust session state with persistence
2. **Error Recovery**: Better handling of partial failures and retries
3. **Multi-branch Support**: Handle multiple concurrent work streams per repository

## Testing

Comprehensive test suite with:

- **Unit Tests**: All major components with mocking
- **Integration Tests**: HTTP client testing with MockWebServer
- **Concurrency Tests**: Thread-safety validation for SessionManager
- **Error Handling Tests**: Exception scenarios and edge cases

## Build & Run

```bash
# Setup environment
cp .env.example .env
# Edit .env with your GitHub token and other settings

# Build and test
./gradlew build

# Run locally
./gradlew run
# Or run the jar directly
java -jar app/build/libs/app.jar
```

## Development Guidelines

### Code Style

- Use existing patterns and conventions
- Maintain comprehensive test coverage
- Follow dependency injection patterns
- Handle errors gracefully with meaningful logging

### Key Classes to Understand

1. **OrcaWorker.processNewIssue()**: Main processing logic
2. **SessionManager**: Thread-safe session state management
3. **GitHubWebhookListener**: Webhook parsing and routing
4. **ClaudeCodeFacade**: Process execution with Claude CLI

### Error Handling Patterns

- IOException for external API failures
- IllegalArgumentException for invalid input formats
- Graceful degradation with appropriate user feedback

## Session Management Details

- **Issue ID Format**: `owner/repo#number`
- **Session Storage**: In-memory ConcurrentHashMap (consider persistence for production)
- **Session Lifecycle**: Created on first interaction, maintained until explicitly removed
- **Thread Safety**: Full thread-safe implementation for concurrent webhook processing

## API Integration Points

### GitHub API

- **Issues**: Read issue details and metadata
- **Comments**: Post status updates and responses
- **Pull Requests**: Create and update PRs (via PullRequestManager)

### Claude Code CLI

- **Process Execution**: Spawns local Claude CLI process
- **Session Continuity**: Uses `--session-id` parameter for conversation context
- **Error Handling**: Parses exit codes and output for success/failure detection

## Comment Processing Details

### How Comment Support Works

1. **Webhook Processing**: `GitHubWebhookListener` now handles both `issues` and `issue_comment` events
2. **Comment Processing**: `OrcaWorker.processIssueComment()` method handles comment-specific logic:
   - Builds context-aware prompts including comment author and content
   - Maintains session continuity by retrieving existing sessions
   - Formats Claude responses as GitHub comments with proper formatting
   - Truncates long responses to stay within GitHub limits (5000 chars)
   - Provides error handling with user-friendly error messages

### Comment Formatting

- Comments from Claude are prefixed with "🤖 **Claude Response:**"
- Long responses are automatically truncated with a notice
- Maintains proper markdown formatting for GitHub display

### Example Conversation Flow

1. **User creates issue**: "Fix authentication bug in user login"
2. **Claude responds**: "✅ Claude successfully processed the request and updated the PR."
3. **User comments**: "Can you also add unit tests?"
4. **Claude responds**: "🤖 **Claude Response:** I'll add comprehensive unit tests for the authentication module..."
5. **Conversation continues** with full context maintained

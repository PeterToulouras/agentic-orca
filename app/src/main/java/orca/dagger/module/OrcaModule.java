package orca.dagger.module;

import dagger.Module;
import dagger.Provides;
import orca.github.GitHubFacade;
import orca.github.GitHubWebhookListener;
import orca.github.PullRequestManager;
import orca.claude.ClaudeCodeFacade;
import orca.docker.DockerTestRunner;
import orca.worker.SessionManager;
import orca.worker.OrcaWorker;
import orca.template.IssueArgumentParser;
import orca.template.TemplateEngine;

import javax.inject.Named;
import javax.inject.Singleton;

@Module
public class OrcaModule {
    @Provides
    @Singleton
    GitHubFacade provideGitHubFacade(@Named("github.token") String token) {
        return new GitHubFacade(token);
    }

    @Provides
    @Singleton
    PullRequestManager providePullRequestManager(GitHubFacade gitHubFacade) {
        return new PullRequestManager(gitHubFacade);
    }

    @Provides
    @Singleton
    ClaudeCodeFacade provideClaudeCodeFacade(@Named("claude.cli.path") String cliPath) {
        return new ClaudeCodeFacade(cliPath);
    }

    @Provides
    @Singleton
    DockerTestRunner provideDockerTestRunner() {
        return new DockerTestRunner();
    }

    @Provides
    @Singleton
    SessionManager provideSessionManager() {
        return new SessionManager();
    }

    @Provides
    @Singleton
    IssueArgumentParser provideIssueArgumentParser() {
        return new IssueArgumentParser();
    }

    @Provides
    @Singleton
    TemplateEngine provideTemplateEngine() {
        return new TemplateEngine();
    }

    @Provides
    @Singleton
    GitHubWebhookListener provideGitHubWebhookListener(OrcaWorker orcaWorker) {
        return new GitHubWebhookListener(orcaWorker);
    }
}

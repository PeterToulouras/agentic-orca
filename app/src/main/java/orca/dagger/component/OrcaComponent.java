package orca.dagger.component;

import dagger.BindsInstance;
import dagger.Component;
import orca.cli.Main;
import orca.dagger.module.OrcaModule;
import orca.github.GitHubWebhookListener;
import orca.github.GitHubFacade;
import orca.github.PullRequestManager;
import orca.claude.ClaudeCodeFacade;
import orca.docker.DockerTestRunner;
import orca.worker.SessionManager;
import orca.worker.OrcaWorker;

import javax.inject.Named;
import javax.inject.Singleton;

@Singleton
@Component(modules = {orca.dagger.module.OrcaModule.class})
public interface OrcaComponent {

    void inject(Main main);

    GitHubFacade githubFacade();

    PullRequestManager pullRequestManagerFacade();

    ClaudeCodeFacade claudeCodeFacade();

    DockerTestRunner dockerTestRunnerFacade();

    SessionManager sessionManager();

    OrcaWorker orcaWorker();

    GitHubWebhookListener githubWebhookListener();

    @Component.Factory
    interface Factory {
        OrcaComponent create(
            @BindsInstance @Named("github.token") String githubToken,
            @BindsInstance @Named("claude.cli.path") String claudeCliPath
        );
    }
}

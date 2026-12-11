package io.github.w0nderfu11.projectcontext.core.application;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfigurationService;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationService;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettingsService;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettingsStore;
import io.github.w0nderfu11.projectcontext.core.security.PolicyScope;
import io.github.w0nderfu11.projectcontext.core.security.RuleType;
import io.github.w0nderfu11.projectcontext.core.server.ServerLifecycleService;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

public final class ApplicationService implements AutoCloseable {

    private final Path projectsConfigurationPath;
    private final Path policyConfigurationPath;

    private final ProjectConfigurationStore projectStore;
    private final ApplicationSettingsStore settingsStore;
    private final ServerLifecycleService server;

    public ApplicationService(Path configurationDirectory)
            throws IOException {

        Path directory = prepareConfigurationDirectory(
                configurationDirectory
        );

        this.projectsConfigurationPath =
                directory.resolve("projects.json");

        this.policyConfigurationPath =
                directory.resolve("policy.json");

        this.projectStore = new ProjectConfigurationStore(
                projectsConfigurationPath
        );

        this.settingsStore = new ApplicationSettingsStore(
                directory.resolve("settings.json")
        );

        initializeConfiguration();

        new ApplicationSettingsService(settingsStore);

        this.server = new ServerLifecycleService(directory);
    }

    public synchronized ApplicationConfiguration getConfiguration()
            throws IOException {

        ProjectConfiguration projects = projectStore.load();

        PolicyConfiguration policy =
                createPolicyStore(projects).load();

        return new ApplicationConfiguration(
                projects,
                policy,
                settingsStore.load()
        );
    }

    public synchronized void addProject(
            String name,
            Path root
    ) throws IOException {

        ProjectConfigurationService service =
                createProjectService();

        createPolicyStore(service.getConfiguration()).load();

        service.addProject(name, root);
    }

    public synchronized void removeProject(String name)
            throws IOException {

        Objects.requireNonNull(name, "project name must not be null");

        ProjectConfigurationService projectService =
                createProjectService();

        PolicyConfigurationService policyService =
                createPolicyService(
                        projectService.getConfiguration()
                );

        PolicyRules rules = policyService.getConfiguration()
                .projects()
                .get(name);

        if (PolicyRules.empty().equals(rules)) {
            policyService.removeEmptyProjectPolicy(name);
        }

        projectService.removeProject(name);
    }

    public synchronized void addRule(
            PolicyScope scope,
            String projectName,
            RuleType type,
            String value
    ) throws IOException {

        PolicyConfigurationService service =
                createPolicyService(projectStore.load());

        service.addRule(
                scope,
                projectName,
                type,
                value
        );
    }

    public synchronized void removeRule(
            PolicyScope scope,
            String projectName,
            RuleType type,
            String value
    ) throws IOException {

        PolicyConfigurationService service =
                createPolicyService(projectStore.load());

        service.removeRule(
                scope,
                projectName,
                type,
                value
        );
    }

    public synchronized void updatePort(int port)
            throws IOException {

        ApplicationSettingsService service =
                new ApplicationSettingsService(settingsStore);

        service.updatePort(port);
    }

    public synchronized void startServer() throws Exception {
        server.start(settingsStore.load().port());
    }

    public synchronized void stopServer() throws Exception {
        server.stop();
    }

    public synchronized void restartServer() throws Exception {
        server.restart(settingsStore.load().port());
    }

    public ServerState getServerState() {
        return server.getState();
    }

    public int getLocalPort() {
        return server.localPort();
    }

    public synchronized Optional<ApplicationConfiguration>
    getActiveConfiguration() {
        return server.getActiveConfiguration();
    }

    public synchronized boolean isRestartRequired()
            throws IOException {

        Optional<ApplicationConfiguration> activeConfiguration =
                server.getActiveConfiguration();

        if (activeConfiguration.isEmpty()) {
            return false;
        }

        return !activeConfiguration.get().equals(
                getConfiguration()
        );
    }

    @Override
    public synchronized void close() throws Exception {
        server.close();
    }

    private void initializeConfiguration() throws IOException {
        boolean projectsMissing = Files.notExists(
                projectsConfigurationPath,
                LinkOption.NOFOLLOW_LINKS
        );

        boolean policyMissing = Files.notExists(
                policyConfigurationPath,
                LinkOption.NOFOLLOW_LINKS
        );

        if (projectsMissing && policyMissing) {
            ProjectConfiguration projects =
                    ProjectConfiguration.empty();

            projectStore.save(projects);

            createPolicyStore(projects).save(
                    PolicyConfiguration.empty()
            );
        }

        ProjectConfiguration projects = projectStore.load();

        createPolicyStore(projects).load();
    }

    private ProjectConfigurationService createProjectService()
            throws IOException {

        return new ProjectConfigurationService(
                projectStore,
                policyConfigurationPath
        );
    }

    private PolicyConfigurationService createPolicyService(
            ProjectConfiguration projects
    ) throws IOException {

        return new PolicyConfigurationService(
                createPolicyStore(projects)
        );
    }

    private PolicyConfigurationStore createPolicyStore(
            ProjectConfiguration projects
    ) {
        return PolicyConfigurationStore.forProjectNames(
                projects.projects().keySet(),
                policyConfigurationPath
        );
    }

    private static Path prepareConfigurationDirectory(
            Path configurationDirectory
    ) throws IOException {

        Objects.requireNonNull(
                configurationDirectory,
                "configurationDirectory must not be null"
        );

        for (Path component : configurationDirectory) {
            if ("..".equals(component.toString())) {
                throw new IllegalArgumentException(
                        "configurationDirectory must not contain '..' segments"
                );
            }
        }

        Path directory = configurationDirectory
                .toAbsolutePath()
                .normalize();

        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            Path parent = directory.getParent();

            if (!parent.toRealPath().equals(parent)) {
                throw new IOException(
                        "Unsafe configuration directory redirection detected"
                );
            }

            Files.createDirectory(directory);
        }

        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(
                    "Configuration path must be a directory"
            );
        }

        if (!directory.toRealPath().equals(directory)) {
            throw new IOException(
                    "Unsafe configuration directory redirection detected"
            );
        }

        return directory;
    }
}
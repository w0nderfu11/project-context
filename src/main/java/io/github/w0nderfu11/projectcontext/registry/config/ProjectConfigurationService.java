package io.github.w0nderfu11.projectcontext.registry.config;

import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfigurationStore;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class ProjectConfigurationService {

    private final ProjectConfigurationStore store;
    private final Path policyConfigurationPath;

    private ProjectConfiguration configuration;

    public ProjectConfigurationService(
            ProjectConfigurationStore store,
            Path policyConfigurationPath
    ) throws IOException {

        this.store = Objects.requireNonNull(
                store,
                "store must not be null"
        );

        this.policyConfigurationPath = Objects.requireNonNull(
                policyConfigurationPath,
                "policyConfigurationPath must not be null"
        );

        this.configuration = store.load();
    }

    public synchronized ProjectConfiguration getConfiguration() {
        return configuration;
    }

    public synchronized void addProject(
            String name,
            Path root
    ) throws IOException {

        validateProjectName(name);
        Objects.requireNonNull(root, "project root must not be null");

        if (configuration.projects().containsKey(name)) {
            throw new IllegalArgumentException(
                    "project is already registered: " + name
            );
        }

        Map<String, String> projects =
                new HashMap<>(configuration.projects());

        projects.put(name, root.toString());

        saveConfiguration(new ProjectConfiguration(projects));
    }

    public synchronized void removeProject(String name)
            throws IOException {

        validateProjectName(name);

        if (!configuration.projects().containsKey(name)) {
            throw new IllegalArgumentException(
                    "project is not registered: " + name
            );
        }

        validateProjectRemoval(name);

        Map<String, String> projects =
                new HashMap<>(configuration.projects());

        projects.remove(name);

        saveConfiguration(new ProjectConfiguration(projects));
    }

    private void saveConfiguration(
            ProjectConfiguration proposedConfiguration
    ) throws IOException {

        store.save(proposedConfiguration);
        configuration = proposedConfiguration;
    }

    private void validateProjectRemoval(String name)
            throws IOException {

        ProjectRegistry registry =
                new ProjectRegistry(configuration.toProjectPaths());

        PolicyConfigurationStore policyStore =
                new PolicyConfigurationStore(
                        registry,
                        policyConfigurationPath
                );

        PolicyConfiguration policy = policyStore.load();

        if (policy.projects().containsKey(name)) {
            throw new IllegalArgumentException(
                    "project has an access policy configuration: " + name
            );
        }
    }

    private void validateProjectName(String name) {
        Objects.requireNonNull(name, "project name must not be null");

        if (name.isBlank()) {
            throw new IllegalArgumentException(
                    "project name must not be blank"
            );
        }
    }
}
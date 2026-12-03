package io.github.w0nderfu11.projectcontext.registry.config;

import io.github.w0nderfu11.projectcontext.configuration.JsonConfigurationStore;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistrationValidator;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;


public final class ProjectConfigurationStore {

    private final JsonConfigurationStore<ProjectConfiguration> configurationStore;

    public ProjectConfigurationStore(Path configurationPath) {
        this.configurationStore = new JsonConfigurationStore<>(
                configurationPath,
                ProjectConfiguration.class,
                "Project configuration"
        );
    }

    public ProjectConfiguration load() throws IOException {
        try {
            ProjectConfiguration configuration = configurationStore.load();
            validateConfiguration(configuration);
            return configuration;

        } catch (IllegalArgumentException e) {
            throw new IOException(
                    "Invalid project configuration: " + e.getMessage(),
                    e
            );
        }
    }

    public void save(ProjectConfiguration configuration) throws IOException {
        Objects.requireNonNull(configuration, "configuration must not be null");

        validateConfiguration(configuration);
        configurationStore.save(configuration);
    }

    private void validateConfiguration(ProjectConfiguration configuration)
            throws IOException {

        for (Map.Entry<String, Path> entry :
                configuration.toProjectPaths().entrySet()) {

            ProjectRegistrationValidator.validateAndResolve(
                    entry.getKey(),
                    entry.getValue()
            );
        }
    }
}
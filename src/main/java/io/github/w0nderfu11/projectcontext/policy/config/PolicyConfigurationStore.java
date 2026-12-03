package io.github.w0nderfu11.projectcontext.policy.config;

import io.github.w0nderfu11.projectcontext.configuration.JsonConfigurationStore;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

public final class PolicyConfigurationStore {

    private static final Logger log =
            LoggerFactory.getLogger(PolicyConfigurationStore.class);

    private final ProjectRegistry projectRegistry;
    private final JsonConfigurationStore<PolicyConfiguration> configurationStore;

    public PolicyConfigurationStore(ProjectRegistry projectRegistry) {
        this.projectRegistry = Objects.requireNonNull(
                projectRegistry,
                "projectRegistry must not be null"
        );
        this.configurationStore = null;
    }

    public PolicyConfigurationStore(
            ProjectRegistry projectRegistry,
            Path configurationPath
    ) {
        this.projectRegistry = Objects.requireNonNull(
                projectRegistry,
                "projectRegistry must not be null"
        );

        this.configurationStore = new JsonConfigurationStore<>(
                configurationPath,
                PolicyConfiguration.class,
                "Policy configuration"
        );
    }

    public PolicyConfiguration load() throws IOException {
        if (configurationStore == null) {
            return PolicyConfiguration.empty();
        }

        try {
            PolicyConfiguration configuration = configurationStore.load();
            configuration.validateProjects(projectRegistry);
            return configuration;

        } catch (IllegalArgumentException e) {
            throw new IOException(
                    "Invalid policy configuration: " + e.getMessage(),
                    e
            );
        }
    }

    public void save(PolicyConfiguration configuration) throws IOException {
        Objects.requireNonNull(configuration, "configuration must not be null");
        configuration.validateProjects(projectRegistry);

        if (configurationStore == null) {
            throw new IOException(
                    "Policy configuration file is not specified"
            );
        }

        configurationStore.save(configuration);
        log.debug("Policy configuration saved");
    }

    void validateProject(String projectName) {
        projectRegistry.getRoot(projectName);
    }
}

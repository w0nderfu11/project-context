package io.github.w0nderfu11.projectcontext.core.application.configuration.policy;

import io.github.w0nderfu11.projectcontext.core.infrastructure.configuration.JsonConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Set;

public final class PolicyConfigurationStore {

    private static final Logger log =
            LoggerFactory.getLogger(PolicyConfigurationStore.class);

    private final Set<String> projectNames;
    private final JsonConfigurationStore<PolicyConfiguration> configurationStore;

    public PolicyConfigurationStore(ProjectRegistry projectRegistry) {
        this.projectNames = registeredNames(projectRegistry);
        this.configurationStore = null;
    }

    public PolicyConfigurationStore(
            ProjectRegistry projectRegistry,
            Path configurationPath
    ) {
        this(configurationPath, registeredNames(projectRegistry));
    }

    private PolicyConfigurationStore(
            Path configurationPath,
            Set<String> projectNames
    ) {
        this.projectNames = Set.copyOf(
                Objects.requireNonNull(
                        projectNames,
                        "projectNames must not be null"
                )
        );

        this.configurationStore = new JsonConfigurationStore<>(
                configurationPath,
                PolicyConfiguration.class,
                "Policy configuration"
        );
    }

    public static PolicyConfigurationStore forProjectNames(
            Set<String> projectNames,
            Path configurationPath
    ) {
        return new PolicyConfigurationStore(
                configurationPath,
                projectNames
        );
    }

    public PolicyConfiguration load() throws IOException {
        if (configurationStore == null) {
            return PolicyConfiguration.empty();
        }

        try {
            PolicyConfiguration configuration = configurationStore.load();
            configuration.validateProjectNames(projectNames);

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
        configuration.validateProjectNames(projectNames);

        if (configurationStore == null) {
            throw new IOException(
                    "Policy configuration file is not specified"
            );
        }

        configurationStore.save(configuration);
        log.debug("Policy configuration saved");
    }

    void validateProject(String projectName) {
        PolicyConfiguration.validateProjectName(
                projectName,
                projectNames
        );
    }

    private static Set<String> registeredNames(
            ProjectRegistry projectRegistry
    ) {
        Objects.requireNonNull(
                projectRegistry,
                "projectRegistry must not be null"
        );

        return Set.copyOf(projectRegistry.getProjectNames());
    }
}
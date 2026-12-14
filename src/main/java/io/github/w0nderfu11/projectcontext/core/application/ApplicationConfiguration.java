package io.github.w0nderfu11.projectcontext.core.application;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettings;

import java.util.Objects;

public record ApplicationConfiguration(
        ProjectConfiguration projects,
        PolicyConfiguration policy,
        ApplicationSettings settings
) {

    public ApplicationConfiguration {
        Objects.requireNonNull(projects, "projects must not be null");
        Objects.requireNonNull(policy, "policy must not be null");
        Objects.requireNonNull(settings, "settings must not be null");
    }
}
package io.github.w0nderfu11.projectcontext.core.services.projects;

import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;

import java.util.List;
import java.util.Objects;

public final class ListProjectsService {

    private final ProjectRegistry projectRegistry;

    public ListProjectsService(ProjectRegistry projectRegistry) {
        this.projectRegistry = Objects.requireNonNull(
                projectRegistry,
                "projectRegistry must not be null"
        );
    }

    public List<String> list() {
        return projectRegistry.getProjectNames();
    }
}
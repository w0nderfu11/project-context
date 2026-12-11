package io.github.w0nderfu11.projectcontext.core.application.configuration.projects;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record ProjectConfiguration(
        Map<String, String> projects
) {

    public ProjectConfiguration {
        Objects.requireNonNull(projects, "projects must not be null");

        Map<String, String> projectRoots = new TreeMap<>();

        for (Map.Entry<String, String> entry : projects.entrySet()) {
            String name = Objects.requireNonNull(
                    entry.getKey(),
                    "project name must not be null"
            );

            String root = Objects.requireNonNull(
                    entry.getValue(),
                    "project root must not be null"
            );

            if (name.isBlank()) {
                throw new IllegalArgumentException(
                        "project name must not be blank"
                );
            }

            if (root.isBlank()) {
                throw new IllegalArgumentException(
                        "project root must not be blank"
                );
            }

            projectRoots.put(name, root);
        }

        projects = Collections.unmodifiableMap(projectRoots);
    }

    public static ProjectConfiguration empty() {
        return new ProjectConfiguration(Map.of());
    }

    public Map<String, Path> toProjectPaths() {
        Map<String, Path> projectPaths = new TreeMap<>();

        projects.forEach((name, root) ->
                projectPaths.put(name, Path.of(root))
        );

        return Collections.unmodifiableMap(projectPaths);
    }
}
package io.github.w0nderfu11.projectcontext.core.application.configuration.projects;

import org.junit.jupiter.api.Test;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectConfigurationTest {

    @Test
    void shouldCreateEmptyConfiguration() {
        ProjectConfiguration configuration = ProjectConfiguration.empty();

        assertTrue(configuration.projects().isEmpty());
        assertTrue(configuration.toProjectPaths().isEmpty());
        assertEquals(
                new ProjectConfiguration(Map.of()),
                configuration
        );
    }

    @Test
    void shouldRejectNullProjects() {
        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new ProjectConfiguration(null)
        );

        assertEquals(
                "projects must not be null",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectNullProjectName() {
        Map<String, String> projects = new HashMap<>();
        projects.put(null, "project");

        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new ProjectConfiguration(projects)
        );

        assertEquals(
                "project name must not be null",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectNullProjectRoot() {
        Map<String, String> projects = new HashMap<>();
        projects.put("project", null);

        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new ProjectConfiguration(projects)
        );

        assertEquals(
                "project root must not be null",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectBlankProjectName() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ProjectConfiguration(
                        Map.of(" ", "project")
                )
        );

        assertEquals(
                "project name must not be blank",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectBlankProjectRoot() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ProjectConfiguration(
                        Map.of("project", " ")
                )
        );

        assertEquals(
                "project root must not be blank",
                exception.getMessage()
        );
    }

    @Test
    void shouldCreateIndependentConfigurationSnapshot() {
        Map<String, String> projects = new HashMap<>();
        projects.put("first", "first-project");

        ProjectConfiguration configuration =
                new ProjectConfiguration(projects);

        projects.put("second", "second-project");
        projects.put("first", "changed-project");

        assertEquals(
                Map.of("first", "first-project"),
                configuration.projects()
        );
    }

    @Test
    void shouldReturnImmutableProjects() {
        ProjectConfiguration configuration =
                new ProjectConfiguration(
                        Map.of("first", "first-project")
                );

        assertThrows(
                UnsupportedOperationException.class,
                () -> configuration.projects().put(
                        "second",
                        "second-project"
                )
        );
    }

    @Test
    void shouldSortProjectsAndPreserveCaseSensitiveNames() {
        ProjectConfiguration configuration =
                new ProjectConfiguration(
                        Map.of(
                                "second", "second-project",
                                "first", "first-project",
                                "First", "another-project"
                        )
                );

        assertEquals(
                List.of("First", "first", "second"),
                List.copyOf(configuration.projects().keySet())
        );
    }

    @Test
    void shouldConvertProjectRootsToPaths() {
        ProjectConfiguration configuration =
                new ProjectConfiguration(
                        Map.of(
                                "first", "first-project",
                                "second", "second-project"
                        )
                );

        assertEquals(
                Map.of(
                        "first", Path.of("first-project"),
                        "second", Path.of("second-project")
                ),
                configuration.toProjectPaths()
        );
    }

    @SuppressWarnings("DataFlowIssue")
    @Test
    void shouldReturnImmutableProjectPaths() {
        ProjectConfiguration configuration =
                new ProjectConfiguration(
                        Map.of("first", "first-project")
                );

        Map<String, Path> projectPaths =
                configuration.toProjectPaths();

        assertThrows(
                UnsupportedOperationException.class,
                () -> projectPaths.put(
                        "second",
                        Path.of("second-project")
                )
        );
    }

    @Test
    void shouldRejectInvalidPathDuringConversion() {
        ProjectConfiguration configuration =
                new ProjectConfiguration(
                        Map.of("project", "invalid\0path")
                );

        assertThrows(
                InvalidPathException.class,
                configuration::toProjectPaths
        );
    }
}
package io.github.w0nderfu11.projectcontext;

import io.github.w0nderfu11.projectcontext.policy.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.registry.config.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.registry.config.ProjectConfigurationStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProjectContextApplicationTest {

    private static final String VALID_JSON = """
            {
              "global": {
                "fileNames": ["secret.txt"],
                "extensions": [],
                "filePaths": [],
                "directoryPaths": []
              },
              "projects": {}
            }
            """;

    @TempDir
    Path tempDir;

    @Test
    void shouldLoadAndApplyConfiguredRule() throws IOException {
        ProjectRegistry registry = registry();
        writeConfiguration(VALID_JSON);

        PolicyConfiguration configuration =
                ProjectContextApplication.loadPolicyConfiguration(
                        registry,
                        policyPath()
                );

        assertEquals(
                List.of("secret.txt"),
                configuration.global().fileNames()
        );

        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(
                registry,
                configuration
        );

        Path file = Files.createFile(
                registry.getRoot("project").resolve("secret.txt")
        );

        ProjectAccessDeniedException exception = assertThrows(
                ProjectAccessDeniedException.class,
                () -> accessPolicy.checkAccess("project", file)
        );

        assertEquals(
                "Access denied by GLOBAL FILE_NAME rule: secret.txt",
                exception.getMessage()
        );
    }

    @Test
    void shouldLoadEmptyRules() throws IOException {
        ProjectRegistry registry = registry();

        writeConfiguration(
                VALID_JSON.replace("[\"secret.txt\"]", "[]")
        );

        assertEquals(
                PolicyConfiguration.empty(),
                ProjectContextApplication.loadPolicyConfiguration(
                        registry,
                        policyPath()
                )
        );
    }

    @Test
    void shouldRejectMissingConfiguration() throws IOException {
        ProjectRegistry registry = registry();

        Path file = policyPath();

        assertThrows(
                NoSuchFileException.class,
                () -> ProjectContextApplication.loadPolicyConfiguration(
                        registry,
                        file
                )
        );
    }

    @Test
    void shouldRejectMalformedConfiguration() throws IOException {
        ProjectRegistry registry = registry();

        writeConfiguration("{");

        assertThrows(
                IOException.class,
                () -> ProjectContextApplication.loadPolicyConfiguration(
                        registry,
                        policyPath()
                )
        );
    }

    @Test
    void shouldRejectInvalidRule() throws IOException {
        ProjectRegistry registry = registry();

        writeConfiguration(
                VALID_JSON.replace(
                        "secret.txt",
                        "private/secret.txt"
                )
        );

        assertThrows(
                IOException.class,
                () -> ProjectContextApplication.loadPolicyConfiguration(
                        registry,
                        policyPath()
                )
        );
    }

    @Test
    void shouldLoadProjectRegistryFromExternalConfiguration()
            throws IOException {

        Path first = Files.createDirectory(
                tempDir.resolve("first-project")
        );

        Path second = Files.createDirectory(
                tempDir.resolve("second-project")
        );

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(projectsPath());

        store.save(
                new ProjectConfiguration(
                        Map.of(
                                "first", first.toString(),
                                "second", second.toString()
                        )
                )
        );

        ProjectRegistry registry =
                ProjectContextApplication.loadProjectRegistry(
                        projectsPath()
                );

        assertEquals(
                List.of("first", "second"),
                registry.getProjectNames()
        );

        assertEquals(
                first.toRealPath(),
                registry.getRoot("first")
        );

        assertEquals(
                second.toRealPath(),
                registry.getRoot("second")
        );
    }

    @Test
    void shouldRejectMissingProjectConfiguration() throws IOException {
        Path file = projectsPath();

        assertThrows(
                NoSuchFileException.class,
                () -> ProjectContextApplication.loadProjectRegistry(file)
        );
    }

    @Test
    void shouldRejectMalformedProjectConfiguration() throws IOException {
        Path file = projectsPath();

        Files.writeString(file, "{");

        assertThrows(
                IOException.class,
                () -> ProjectContextApplication.loadProjectRegistry(file)
        );
    }

    @Test
    void shouldRejectEmptyProjectRegistry() throws IOException {
        Path file = projectsPath();

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        store.save(ProjectConfiguration.empty());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> ProjectContextApplication.loadProjectRegistry(file)
        );

        assertEquals(
                "projects must not be empty",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectPolicyForUnregisteredProject() throws IOException {
        ProjectRegistry registry = registry();

        writeConfiguration("""
                {
                  "global": {
                    "fileNames": [],
                    "extensions": [],
                    "filePaths": [],
                    "directoryPaths": []
                  },
                  "projects": {
                    "unknown": {
                      "fileNames": [],
                      "extensions": [],
                      "filePaths": [],
                      "directoryPaths": []
                    }
                  }
                }
                """);

        assertThrows(
                IOException.class,
                () -> ProjectContextApplication.loadPolicyConfiguration(
                        registry,
                        policyPath()
                )
        );
    }

    private ProjectRegistry registry() throws IOException {
        Path project = Files.createDirectory(
                tempDir.resolve("project")
        );

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(projectsPath());

        store.save(
                new ProjectConfiguration(
                        Map.of("project", project.toString())
                )
        );

        return ProjectContextApplication.loadProjectRegistry(
                projectsPath()
        );
    }

    private void writeConfiguration(String json) throws IOException {
        Files.writeString(
                policyPath(),
                json
        );
    }

    private Path configurationDirectory() throws IOException {
        return Files.createDirectories(
                tempDir.toRealPath().resolve("config")
        );
    }

    private Path projectsPath() throws IOException {
        return configurationDirectory().resolve("projects.json");
    }

    private Path policyPath() throws IOException {
        return configurationDirectory().resolve("policy.json");
    }
}
package io.github.w0nderfu11.projectcontext.core.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerLifecycleConfigurationTest {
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

        PolicyConfiguration configuration = ServerLifecycleService.loadPolicyConfiguration(registry, policyPath());

        assertEquals(List.of("secret.txt"), configuration.global().fileNames());

        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, configuration);
        Path file = Files.createFile(registry.getRoot("project").resolve("secret.txt"));

        ProjectAccessDeniedException exception = assertThrows(ProjectAccessDeniedException.class,
                () -> accessPolicy.checkAccess("project", file));

        assertEquals("Access denied by GLOBAL FILE_NAME rule: secret.txt", exception.getMessage());
    }

    @Test
    void shouldLoadEmptyRules() throws IOException {
        ProjectRegistry registry = registry();

        writeConfiguration(VALID_JSON.replace("[\"secret.txt\"]", "[]"));

        assertEquals(
                PolicyConfiguration.empty(), ServerLifecycleService.loadPolicyConfiguration(registry, policyPath()));
    }

    @Test
    void shouldRejectMissingConfiguration() throws IOException {
        ProjectRegistry registry = registry();
        Path file = policyPath();

        assertThrows(NoSuchFileException.class, () -> ServerLifecycleService.loadPolicyConfiguration(registry, file));
    }

    @Test
    void shouldRejectMalformedConfiguration() throws IOException {
        ProjectRegistry registry = registry();

        writeConfiguration("{");

        assertThrows(IOException.class, () -> ServerLifecycleService.loadPolicyConfiguration(registry, policyPath()));
    }

    @Test
    void shouldRejectInvalidRule() throws IOException {
        ProjectRegistry registry = registry();

        writeConfiguration(VALID_JSON.replace("secret.txt", "private/secret.txt"));

        assertThrows(IOException.class, () -> ServerLifecycleService.loadPolicyConfiguration(registry, policyPath()));
    }

    @Test
    void shouldLoadProjectRegistryFromExternalConfiguration() throws IOException {
        Path first = Files.createDirectory(tempDir.toRealPath().resolve("first-project"));
        Path second = Files.createDirectory(tempDir.toRealPath().resolve("second-project"));
        ProjectConfigurationStore store = new ProjectConfigurationStore(projectsPath());

        store.save(new ProjectConfiguration(Map.of("first", first.toString(), "second", second.toString())));

        ProjectRegistry registry = ServerLifecycleService.loadProjectRegistry(projectsPath());

        assertEquals(List.of("first", "second"), registry.getProjectNames());
        assertEquals(first.toRealPath(), registry.getRoot("first"));
        assertEquals(second.toRealPath(), registry.getRoot("second"));
    }

    @Test
    void shouldRejectNonCanonicalRootWhenLoadingSavedRegistry() throws IOException {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("project"));
        Path file = projectsPath();
        ProjectConfigurationStore store = new ProjectConfigurationStore(file);

        ProjectConfiguration configuration = new ProjectConfiguration(
                Map.of("example", project.resolve(".").toString()));

        store.save(configuration);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> ServerLifecycleService.loadProjectRegistry(file));

        assertTrue(exception.getMessage().contains("'example'"));
        assertEquals(configuration, store.load());
    }

    @Test
    void shouldRejectSavedCaseInsensitiveAliasWithoutRewritingIt() throws Exception {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("Project"));
        Path alias = project.resolveSibling("project");

        assumeTrue(
                Files.exists(alias) && !alias.toRealPath().toString().equals(alias.toString()),
                "Case-insensitive alias with canonical spelling required");

        Path file = projectsPath();
        ProjectConfigurationStore store = new ProjectConfigurationStore(file);

        store.save(new ProjectConfiguration(Map.of("example", alias.toString())));

        writeConfiguration(VALID_JSON);

        String original = Files.readString(file);

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory())) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> service.start(0));

            assertTrue(exception.getMessage().contains("'example'"));
            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertEquals(original, Files.readString(file));
        }
    }

    @Test
    void shouldRejectMissingProjectConfiguration() throws IOException {
        Path file = projectsPath();

        assertThrows(NoSuchFileException.class, () -> ServerLifecycleService.loadProjectRegistry(file));
    }

    @Test
    void shouldRejectMalformedProjectConfiguration() throws IOException {
        Path file = projectsPath();

        Files.writeString(file, "{");

        assertThrows(IOException.class, () -> ServerLifecycleService.loadProjectRegistry(file));
    }

    @Test
    void shouldRejectEmptyProjectRegistry() throws IOException {
        Path file = projectsPath();
        ProjectConfigurationStore store = new ProjectConfigurationStore(file);

        store.save(ProjectConfiguration.empty());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> ServerLifecycleService.loadProjectRegistry(file));

        assertEquals("projects must not be empty", exception.getMessage());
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

        assertThrows(IOException.class, () -> ServerLifecycleService.loadPolicyConfiguration(registry, policyPath()));
    }

    @Test
    void shouldRejectMissingProjectDirectoryOnServerStart() throws Exception {
        Path directory = configurationDirectory();
        Path missing = tempDir.toRealPath().resolve("missing-project");
        ProjectConfigurationStore store = new ProjectConfigurationStore(projectsPath());
        ProjectConfiguration configuration = new ProjectConfiguration(Map.of("project", missing.toString()));

        store.save(configuration);
        writeConfiguration(VALID_JSON);

        try (ServerLifecycleService service = new ServerLifecycleService(directory)) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> service.start(0));

            assertEquals("Invalid saved root for project 'project': " + "project path does not exist: " + missing,
                    exception.getMessage());

            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            assertEquals(configuration, store.load());
        }
    }

    @Test
    void shouldRejectRegularFileAsProjectRootOnServerStart() throws Exception {
        Path directory = configurationDirectory();
        Path file = Files.createFile(tempDir.toRealPath().resolve("project.txt"));
        ProjectConfigurationStore store = new ProjectConfigurationStore(projectsPath());
        ProjectConfiguration configuration = new ProjectConfiguration(Map.of("project", file.toString()));

        store.save(configuration);
        writeConfiguration(VALID_JSON);

        try (ServerLifecycleService service = new ServerLifecycleService(directory)) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> service.start(0));

            assertEquals("Invalid saved root for project 'project': " + "project path must be a directory: " + file,
                    exception.getMessage());

            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            assertEquals(configuration, store.load());
        }
    }

    @Test
    void shouldRejectEmptyProjectConfigurationOnServerStart() throws Exception {
        Path directory = configurationDirectory();
        ProjectConfigurationStore store = new ProjectConfigurationStore(projectsPath());

        store.save(ProjectConfiguration.empty());
        writeConfiguration(VALID_JSON);

        try (ServerLifecycleService service = new ServerLifecycleService(directory)) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> service.start(0));

            assertEquals("projects must not be empty", exception.getMessage());
            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            assertEquals(ProjectConfiguration.empty(), store.load());
        }
    }

    private ProjectRegistry registry() throws IOException {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("project"));
        ProjectConfigurationStore store = new ProjectConfigurationStore(projectsPath());

        store.save(new ProjectConfiguration(Map.of("project", project.toString())));

        return ServerLifecycleService.loadProjectRegistry(projectsPath());
    }

    private void writeConfiguration(String json) throws IOException {
        Files.writeString(policyPath(), json);
    }

    private Path configurationDirectory() throws IOException {
        return Files.createDirectories(tempDir.toRealPath().resolve("config"));
    }

    private Path projectsPath() throws IOException {
        return configurationDirectory().resolve("projects.json");
    }

    private Path policyPath() throws IOException {
        return configurationDirectory().resolve("policy.json");
    }
}

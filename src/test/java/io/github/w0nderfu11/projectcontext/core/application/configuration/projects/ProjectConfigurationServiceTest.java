package io.github.w0nderfu11.projectcontext.core.application.configuration.projects;

import io.github.w0nderfu11.projectcontext.core.infrastructure.configuration.JsonConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectConfigurationServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldLoadExistingConfiguration() throws IOException {
        Path project = createProject("first");

        ProjectConfiguration initial = new ProjectConfiguration(
                Map.of("first", project.toString())
        );

        ProjectConfigurationStore store = store(initial);
        ProjectConfigurationService service = service(store);

        assertEquals(initial, service.getConfiguration());
    }

    @Test
    void shouldAddProjectsAndPersistConfiguration() throws IOException {
        ProjectConfigurationStore store = store(
                ProjectConfiguration.empty()
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration original = service.getConfiguration();

        Path first = createProject("first");
        Path second = createProject("second");

        service.addProject("first", first);
        service.addProject("second", second);

        assertEquals(
                Map.of(
                        "first", first.toString(),
                        "second", second.toString()
                ),
                service.getConfiguration().projects()
        );

        assertEquals(
                service.getConfiguration(),
                store.load()
        );

        assertEquals(
                ProjectConfiguration.empty(),
                original
        );

        ProjectConfigurationService restarted = service(store);

        assertEquals(
                service.getConfiguration(),
                restarted.getConfiguration()
        );
    }

    @Test
    void shouldRejectDuplicateProjectName() throws IOException {
        Path first = createProject("first");
        Path second = createProject("second");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", first.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.addProject("first", second)
        );

        assertEquals(
                "project is already registered: first",
                exception.getMessage()
        );

        assertSame(snapshot, service.getConfiguration());
        assertEquals(snapshot, store.load());
    }

    @Test
    void shouldRejectInvalidArgumentsOnAddition() throws IOException {
        ProjectConfigurationStore store = store(
                ProjectConfiguration.empty()
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        Path project = createProject("first");

        assertThrows(
                NullPointerException.class,
                () -> service.addProject(null, project)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.addProject(" ", project)
        );

        assertThrows(
                NullPointerException.class,
                () -> service.addProject("first", null)
        );

        assertSame(snapshot, service.getConfiguration());
        assertEquals(snapshot, store.load());
    }

    @Test
    void shouldRejectInvalidProjectRoots() throws IOException {
        ProjectConfigurationStore store = store(
                ProjectConfiguration.empty()
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        Path regularFile = Files.createFile(
                tempDir.resolve("project.txt")
        );

        for (Path root : List.of(
                Path.of("relative-project"),
                tempDir.resolve("missing-project"),
                regularFile
        )) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.addProject("first", root)
            );

            assertSame(snapshot, service.getConfiguration());
            assertEquals(snapshot, store.load());
        }
    }

    @Test
    void shouldRemoveRegistrationWithoutDeletingProjectFiles()
            throws IOException {

        Path first = createProject("first");
        Path second = createProject("second");

        Path file = Files.writeString(
                first.resolve("original.txt"),
                "original content"
        );

        ProjectConfiguration initial = new ProjectConfiguration(
                Map.of(
                        "first", first.toString(),
                        "second", second.toString()
                )
        );

        ProjectConfigurationStore store = store(initial);
        ProjectConfigurationService service = service(store);

        ProjectRegistry activeRegistry = new ProjectRegistry(
                initial.toProjectPaths()
        );

        service.removeProject("first");

        assertEquals(
                Map.of("second", second.toString()),
                service.getConfiguration().projects()
        );

        assertEquals(
                service.getConfiguration(),
                store.load()
        );

        assertTrue(Files.isDirectory(first));
        assertEquals("original content", Files.readString(file));

        assertEquals(
                List.of("first", "second"),
                activeRegistry.getProjectNames()
        );

        assertEquals(
                first.toRealPath(),
                activeRegistry.getRoot("first")
        );

        assertEquals(2, initial.projects().size());
    }

    @Test
    void shouldRemoveLastRegisteredProject() throws IOException {
        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);

        service.removeProject("first");

        assertEquals(
                ProjectConfiguration.empty(),
                service.getConfiguration()
        );

        assertEquals(
                ProjectConfiguration.empty(),
                store.load()
        );

        assertTrue(Files.isDirectory(project));
    }

    @Test
    void shouldRejectInvalidArgumentsOnRemoval() throws IOException {
        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        assertThrows(
                NullPointerException.class,
                () -> service.removeProject(null)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.removeProject(" ")
        );

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.removeProject("unknown")
        );

        assertEquals(
                "project is not registered: unknown",
                exception.getMessage()
        );

        assertSame(snapshot, service.getConfiguration());
        assertEquals(snapshot, store.load());
    }

    @Test
    void shouldRejectRemovalWhenProjectHasPersistedPolicy()
            throws IOException {

        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        PolicyRules rules = new PolicyRules(
                List.of("secret.txt"),
                List.of(),
                List.of(),
                List.of()
        );

        for (PolicyRules projectRules : List.of(
                rules,
                PolicyRules.empty()
        )) {
            PolicyConfiguration policy = new PolicyConfiguration(
                    PolicyRules.empty(),
                    Map.of("first", projectRules)
            );

            savePolicy(policy);

            byte[] originalPolicy = Files.readAllBytes(policyPath());

            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> service.removeProject("first")
            );

            assertEquals(
                    "project has an access policy configuration: first",
                    exception.getMessage()
            );

            assertSame(snapshot, service.getConfiguration());
            assertEquals(snapshot, store.load());

            assertArrayEquals(
                    originalPolicy,
                    Files.readAllBytes(policyPath())
            );
        }
    }

    @Test
    void shouldRemoveProjectAndPreserveUnrelatedPolicy()
            throws IOException {

        Path first = createProject("first");
        Path second = createProject("second");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of(
                                "first", first.toString(),
                                "second", second.toString()
                        )
                )
        );

        PolicyRules rules = new PolicyRules(
                List.of("secret.txt"),
                List.of(),
                List.of(),
                List.of()
        );

        PolicyConfiguration policy = new PolicyConfiguration(
                rules,
                Map.of("second", rules)
        );

        savePolicy(policy);

        byte[] originalPolicy = Files.readAllBytes(policyPath());

        ProjectConfigurationService service = service(store);

        service.removeProject("first");

        assertEquals(
                Map.of("second", second.toString()),
                store.load().projects()
        );

        assertArrayEquals(
                originalPolicy,
                Files.readAllBytes(policyPath())
        );
    }

    @Test
    void shouldRejectRemovalWhenPolicyConfigurationIsMissing()
            throws IOException {

        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        Files.delete(policyPath());

        assertThrows(
                NoSuchFileException.class,
                () -> service.removeProject("first")
        );

        assertSame(snapshot, service.getConfiguration());
        assertEquals(snapshot, store.load());
        assertFalse(Files.exists(policyPath()));
    }

    @Test
    void shouldRejectRemovalWhenPolicyConfigurationIsInvalid()
            throws IOException {

        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        Files.writeString(policyPath(), "{");

        assertThrows(
                IOException.class,
                () -> service.removeProject("first")
        );

        assertSame(snapshot, service.getConfiguration());
        assertEquals(snapshot, store.load());
        assertEquals("{", Files.readString(policyPath()));
    }

    @Test
    void shouldKeepLastSavedSnapshotOnFailureAndAllowRetry()
            throws IOException {

        Path first = createProject("first");
        Path second = createProject("second");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", first.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        Path file = projectsPath();

        Path backup = Files.move(
                file,
                tempDir.toRealPath().resolve("backup.json")
        );

        Files.createDirectory(file);

        Path marker = Files.createFile(
                file.resolve("marker")
        );

        assertThrows(
                IOException.class,
                () -> service.addProject("second", second)
        );

        assertThrows(
                IOException.class,
                () -> service.removeProject("first")
        );

        assertSame(snapshot, service.getConfiguration());
        assertTrue(Files.exists(marker));

        Files.delete(marker);
        Files.delete(file);
        Files.move(backup, file);

        assertEquals(snapshot, store.load());

        service.addProject("second", second);
        service.removeProject("first");

        assertEquals(
                Map.of("second", second.toString()),
                service.getConfiguration().projects()
        );

        assertEquals(
                service.getConfiguration(),
                store.load()
        );
    }

    @Test
    void shouldRetainBothConcurrentAdditions() throws Exception {
        ProjectConfigurationStore store = store(
                ProjectConfiguration.empty()
        );

        ProjectConfigurationService service = service(store);

        Path firstProject = createProject("first");
        Path secondProject = createProject("second");

        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Void> first = executor.submit(() -> {
                start.await();
                service.addProject("first", firstProject);
                return null;
            });

            Future<Void> second = executor.submit(() -> {
                start.await();
                service.addProject("second", secondProject);
                return null;
            });

            start.countDown();

            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }

        assertEquals(
                Map.of(
                        "first", firstProject.toString(),
                        "second", secondProject.toString()
                ),
                service.getConfiguration().projects()
        );

        assertEquals(
                service.getConfiguration(),
                store.load()
        );
    }

    @Test
    void shouldRejectNullConstructorArguments() throws IOException {
        ProjectConfigurationStore store = store(
                ProjectConfiguration.empty()
        );

        Path policyFile = policyPath();

        assertThrows(
                NullPointerException.class,
                () -> new ProjectConfigurationService(null, policyFile)
        );

        assertThrows(
                NullPointerException.class,
                () -> new ProjectConfigurationService(store, null)
        );
    }

    @Test
    void shouldFailInitializationWhenConfigurationIsMissing()
            throws IOException {

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(projectsPath());

        assertThrows(
                NoSuchFileException.class,
                () -> service(store)
        );
    }

    private Path createProject(String name) throws IOException {
        return Files.createDirectory(
                tempDir.toRealPath().resolve(name)
        );
    }

    private Path projectsPath() throws IOException {
        return tempDir.toRealPath().resolve("projects.json");
    }

    private Path policyPath() throws IOException {
        return tempDir.toRealPath().resolve("policy.json");
    }

    private ProjectConfigurationStore store(
            ProjectConfiguration initial
    ) throws IOException {

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(projectsPath());

        store.save(initial);
        savePolicy(PolicyConfiguration.empty());

        return store;
    }

    private ProjectConfigurationService service(
            ProjectConfigurationStore store
    ) throws IOException {

        return new ProjectConfigurationService(
                store,
                policyPath()
        );
    }

    private void savePolicy(PolicyConfiguration configuration)
            throws IOException {

        JsonConfigurationStore<PolicyConfiguration> store =
                new JsonConfigurationStore<>(
                        policyPath(),
                        PolicyConfiguration.class,
                        "Policy configuration"
                );

        store.save(configuration);
    }

    @Test
    void shouldRemoveProjectWhoseDirectoryNoLongerExists()
            throws IOException {

        Path first = createProject("first");
        Path second = createProject("second");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of(
                                "first", first.toString(),
                                "second", second.toString()
                        )
                )
        );

        ProjectConfigurationService service = service(store);

        PolicyConfiguration policy = new PolicyConfiguration(
                PolicyRules.empty(),
                Map.of(
                        "second",
                        new PolicyRules(
                                List.of("secret.txt"),
                                List.of(),
                                List.of(),
                                List.of()
                        )
                )
        );

        savePolicy(policy);

        byte[] originalPolicy = Files.readAllBytes(policyPath());

        Files.delete(first);

        service.removeProject("first");

        assertEquals(
                Map.of("second", second.toString()),
                service.getConfiguration().projects()
        );

        assertEquals(
                service.getConfiguration(),
                store.load()
        );

        assertFalse(Files.exists(first));
        assertTrue(Files.isDirectory(second));

        assertArrayEquals(
                originalPolicy,
                Files.readAllBytes(policyPath())
        );
    }

    @Test
    void shouldRemoveLastProjectWhoseDirectoryNoLongerExists()
            throws IOException {

        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);

        Files.delete(project);

        service.removeProject("first");

        assertEquals(
                ProjectConfiguration.empty(),
                service.getConfiguration()
        );

        assertEquals(
                ProjectConfiguration.empty(),
                store.load()
        );

        assertFalse(Files.exists(project));
    }

    @Test
    void shouldRejectMissingProjectRemovalWhenReferencedByPolicy()
            throws IOException {

        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        savePolicy(
                new PolicyConfiguration(
                        PolicyRules.empty(),
                        Map.of("first", PolicyRules.empty())
                )
        );

        byte[] originalProjects = Files.readAllBytes(projectsPath());
        byte[] originalPolicy = Files.readAllBytes(policyPath());

        Files.delete(project);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.removeProject("first")
        );

        assertEquals(
                "project has an access policy configuration: first",
                exception.getMessage()
        );

        assertSame(snapshot, service.getConfiguration());

        assertArrayEquals(
                originalProjects,
                Files.readAllBytes(projectsPath())
        );

        assertArrayEquals(
                originalPolicy,
                Files.readAllBytes(policyPath())
        );
    }

    @Test
    void shouldAllowRemovalWhenRemainingProjectDirectoryIsMissing()
            throws IOException {

        Path first = createProject("first");
        Path second = createProject("second");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of(
                                "first", first.toString(),
                                "second", second.toString()
                        )
                )
        );

        ProjectConfigurationService service = service(store);

        byte[] originalPolicy = Files.readAllBytes(policyPath());

        Files.delete(second);

        service.removeProject("first");

        ProjectConfiguration expected =
                new ProjectConfiguration(
                        Map.of("second", second.toString())
                );

        assertEquals(expected, service.getConfiguration());
        assertEquals(expected, store.load());

        assertTrue(Files.isDirectory(first));
        assertFalse(Files.exists(second));

        assertArrayEquals(
                originalPolicy,
                Files.readAllBytes(policyPath())
        );
    }

    @Test
    void shouldRejectRemovalWhenPolicyReferencesUnregisteredProject()
            throws IOException {

        Path project = createProject("first");

        ProjectConfigurationStore store = store(
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                )
        );

        ProjectConfigurationService service = service(store);
        ProjectConfiguration snapshot = service.getConfiguration();

        savePolicy(
                new PolicyConfiguration(
                        PolicyRules.empty(),
                        Map.of("unknown", PolicyRules.empty())
                )
        );

        byte[] originalProjects = Files.readAllBytes(projectsPath());
        byte[] originalPolicy = Files.readAllBytes(policyPath());

        IOException exception = assertThrows(
                IOException.class,
                () -> service.removeProject("first")
        );

        assertEquals(
                "Invalid policy configuration: project is not registered: unknown",
                exception.getMessage()
        );

        assertSame(snapshot, service.getConfiguration());

        assertArrayEquals(
                originalProjects,
                Files.readAllBytes(projectsPath())
        );

        assertArrayEquals(
                originalPolicy,
                Files.readAllBytes(policyPath())
        );
    }

    @Test
    void shouldRemoveProjectUnavailableBeforeInitialization()
            throws IOException {

        Path project = createProject("first");

        ProjectConfiguration initial =
                new ProjectConfiguration(
                        Map.of("first", project.toString())
                );

        ProjectConfigurationStore store = store(initial);

        Files.delete(project);

        ProjectConfigurationService service = service(store);

        assertEquals(initial, service.getConfiguration());

        service.removeProject("first");

        assertEquals(
                ProjectConfiguration.empty(),
                service.getConfiguration()
        );

        assertEquals(
                ProjectConfiguration.empty(),
                store.load()
        );

        assertFalse(Files.exists(project));
    }


}
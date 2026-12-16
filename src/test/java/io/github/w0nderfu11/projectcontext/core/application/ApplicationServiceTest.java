package io.github.w0nderfu11.projectcontext.core.application;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettings;
import io.github.w0nderfu11.projectcontext.core.security.PolicyScope;
import io.github.w0nderfu11.projectcontext.core.security.RuleType;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ApplicationServiceTest {
    private static final String HOST = "127.0.0.1";

    @TempDir
    Path tempDir;

    @Test
    void shouldInitializeDefaultConfigurationOnFirstLaunch() throws Exception {
        Path directory = configurationDirectory();

        assertFalse(Files.exists(directory));

        try (ApplicationService service = new ApplicationService(directory)) {
            ApplicationConfiguration configuration = service.getConfiguration();

            assertEquals(ProjectConfiguration.empty(), configuration.projects());
            assertEquals(PolicyConfiguration.empty(), configuration.policy());
            assertEquals(ApplicationSettings.defaults(), configuration.settings());

            assertTrue(Files.isRegularFile(directory.resolve("projects.json")));
            assertTrue(Files.isRegularFile(directory.resolve("policy.json")));
            assertTrue(Files.isRegularFile(directory.resolve("settings.json")));

            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldPreserveFirstFileIfCreatedBeforePublication() throws Exception {
        Path directory = Files.createDirectory(configurationDirectory());
        Path projects = Files.writeString(directory.resolve("projects.json"), "existing");
        Path policy = directory.resolve("policy.json");
        IOException failure = assertThrows(IOException.class, () -> InitialConfiguration.create(projects, policy));

        assertInstanceOf(FileAlreadyExistsException.class, failure.getCause());
        assertEquals("existing", Files.readString(projects));
        assertFalse(Files.exists(policy));
        assertOnlyFile(directory, projects);
    }

    @Test
    void shouldRollBackInitialProjectsAndAllowRetry() throws Exception {
        Path directory = Files.createDirectory(configurationDirectory());
        Path projects = directory.resolve("projects.json");
        Path policy = Files.writeString(directory.resolve("policy.json"), "existing");
        IOException failure = assertThrows(IOException.class, () -> InitialConfiguration.create(projects, policy));

        assertInstanceOf(FileAlreadyExistsException.class, failure.getCause());
        assertEquals(0, failure.getCause().getSuppressed().length);
        assertEquals("existing", Files.readString(policy));
        assertOnlyFile(directory, policy);

        Files.delete(policy);

        try (ApplicationService service = new ApplicationService(directory)) {
            assertEquals(ProjectConfiguration.empty(), service.getConfiguration().projects());
            assertEquals(PolicyConfiguration.empty(), service.getConfiguration().policy());
        }
    }

    @Test
    void shouldKeepReplacedFileAndReportRollbackFailure() throws Exception {
        Path directory = Files.createDirectory(configurationDirectory());
        Path projects = directory.resolve("projects.json");
        Path policy = Files.writeString(directory.resolve("policy.json"), "existing");

        try (InitialConfiguration.StagedFile first = new InitialConfiguration.StagedFile(projects);
                InitialConfiguration.StagedFile second = new InitialConfiguration.StagedFile(policy)) {
            Files.writeString(first.path(), "original");
            byte[] content = Files.readAllBytes(first.path());

            try (FileChannel original = InitialConfiguration.open(first.path())) {
                first.publish();
                Files.move(projects, directory.resolve("moved.json"));
                Files.write(projects, content);

                assertThrows(FileAlreadyExistsException.class, second::publish);

                IOException failure = assertThrows(IOException.class, () -> first.rollback(original, content));

                assertTrue(failure.getMessage().contains("Cannot safely remove"));
            }

            assertArrayEquals(content, Files.readAllBytes(projects));
            assertEquals("existing", Files.readString(policy));
        }
    }

    @Test
    void shouldPreservePublicationAndCleanupErrorsWhenRollbackIsBlocked() throws Exception {
        Path directory = Files.createDirectory(configurationDirectory());
        Path projects = directory.resolve("projects.json");
        Path policy = Files.writeString(directory.resolve("policy.json"), "existing");

        try (InitialConfiguration.StagedFile first = new InitialConfiguration.StagedFile(projects);
                InitialConfiguration.StagedFile second = new InitialConfiguration.StagedFile(policy)) {
            Files.writeString(first.path(), "original");

            try (FileChannel channel = InitialConfiguration.open(first.path());
                    FileLock lock = channel.lock(100, 1, false)) {
                IOException failure = assertThrows(FileAlreadyExistsException.class,
                        () -> InitialConfiguration.publish(first, second));

                assertEquals(1, failure.getSuppressed().length);
                assertTrue(lock.isValid());
            }
        }

        assertEquals("original", Files.readString(projects));
        assertEquals("existing", Files.readString(policy));
    }

    @Test
    void shouldPreserveChangesToInitiallyPublishedFile() throws Exception {
        Path directory = Files.createDirectory(configurationDirectory());
        Path projects = directory.resolve("projects.json");

        try (InitialConfiguration.StagedFile first = new InitialConfiguration.StagedFile(projects)) {
            Files.writeString(first.path(), "original");
            byte[] content = Files.readAllBytes(first.path());

            try (FileChannel original = InitialConfiguration.open(first.path())) {
                first.publish();
                Files.writeString(projects, "modified");

                assertThrows(IOException.class, () -> first.rollback(original, content));
            }

            assertEquals("modified", Files.readString(projects));
        }

        assertOnlyFile(directory, projects);
    }

    @Test
    void shouldRejectEmptyProjectsWithoutPolicyAndPreserveSettings() throws Exception {
        Path directory = configurationDirectory();

        try (ApplicationService service = new ApplicationService(directory)) {
            service.updatePort(9000);
        }

        Path projects = directory.resolve("projects.json");
        Path policy = directory.resolve("policy.json");
        Path settings = directory.resolve("settings.json");
        byte[] originalProjects = Files.readAllBytes(projects);
        byte[] originalSettings = Files.readAllBytes(settings);

        Files.delete(policy);

        IOException failure = assertThrows(IOException.class, () -> new ApplicationService(directory));

        assertTrue(failure.getMessage().contains("policy.json"));
        assertTrue(failure.getMessage().contains("trusted backup"));
        assertFalse(Files.exists(policy));
        assertArrayEquals(originalProjects, Files.readAllBytes(projects));
        assertArrayEquals(originalSettings, Files.readAllBytes(settings));
    }

    @Test
    void shouldPreserveExistingConfigurationOnInitialization() throws Exception {
        Path directory = configurationDirectory();
        Path project = createProject("project");

        ApplicationConfiguration expected;

        try (ApplicationService service = new ApplicationService(directory)) {
            service.addProject("project", project);

            service.addRule(PolicyScope.PROJECT, "project", RuleType.FILE_NAME, "secret.txt");

            service.updatePort(9000);

            expected = service.getConfiguration();
        }

        byte[] projects = Files.readAllBytes(directory.resolve("projects.json"));

        byte[] policy = Files.readAllBytes(directory.resolve("policy.json"));

        byte[] settings = Files.readAllBytes(directory.resolve("settings.json"));

        try (ApplicationService service = new ApplicationService(directory)) {
            assertEquals(expected, service.getConfiguration());

            assertArrayEquals(projects, Files.readAllBytes(directory.resolve("projects.json")));
            assertArrayEquals(policy, Files.readAllBytes(directory.resolve("policy.json")));
            assertArrayEquals(settings, Files.readAllBytes(directory.resolve("settings.json")));
        }
    }

    @Test
    void shouldRejectMissingPolicyConfiguration() throws Exception {
        Path directory = configurationDirectory();

        try (ApplicationService service = new ApplicationService(directory)) {
            service.addProject("project", createProject("project"));
        }

        Path policy = directory.resolve("policy.json");
        Path projects = directory.resolve("projects.json");

        byte[] originalProjects = Files.readAllBytes(projects);

        Files.delete(policy);

        assertInitializationFails(IOException.class, directory);

        assertFalse(Files.exists(policy));

        assertArrayEquals(originalProjects, Files.readAllBytes(projects));
    }

    @Test
    void shouldRejectMissingProjectConfiguration() throws Exception {
        Path directory = configurationDirectory();

        try (ApplicationService service = new ApplicationService(directory)) {
            service.addRule(PolicyScope.GLOBAL, null, RuleType.FILE_NAME, "secret.txt");
        }

        Path projects = directory.resolve("projects.json");
        Path policy = directory.resolve("policy.json");

        byte[] originalPolicy = Files.readAllBytes(policy);

        Files.delete(projects);

        assertInitializationFails(IOException.class, directory);

        assertFalse(Files.exists(projects));

        assertArrayEquals(originalPolicy, Files.readAllBytes(policy));
    }

    @Test
    void shouldRejectMalformedPolicyWithoutReplacingIt() throws Exception {
        Path directory = configurationDirectory();

        try (ApplicationService service = new ApplicationService(directory)) {
            assertEquals(PolicyConfiguration.empty(), service.getConfiguration().policy());
        }

        Path policy = directory.resolve("policy.json");

        Files.writeString(policy, "{");

        assertInitializationFails(IOException.class, directory);

        assertEquals("{", Files.readString(policy));
    }

    @Test
    void shouldRejectInvalidSettingsWithoutReplacingThem() throws Exception {
        Path directory = configurationDirectory();

        try (ApplicationService service = new ApplicationService(directory)) {
            assertEquals(ApplicationSettings.defaults(), service.getConfiguration().settings());
        }

        Path settings = directory.resolve("settings.json");
        String invalidSettings = "{\"port\": 0}";

        Files.writeString(settings, invalidSettings);

        assertInitializationFails(IOException.class, directory);

        assertEquals(invalidSettings, Files.readString(settings));
    }

    @Test
    void shouldRejectInvalidConfigurationDirectory() throws IOException {
        Path directory = tempDir.toRealPath();
        Path file = Files.createFile(directory.resolve("config.txt"));

        assertInitializationFails(NullPointerException.class, null);
        assertInitializationFails(IOException.class, file);
        assertInitializationFails(IllegalArgumentException.class, directory.resolve("..").resolve("config"));
    }

    @Test
    void shouldUseCurrentProjectNamesForPolicyOperations() throws Exception {
        try (ApplicationService service = new ApplicationService(configurationDirectory())) {
            Path project = createProject("project");

            service.addProject("project", project);

            service.addRule(PolicyScope.PROJECT, "project", RuleType.FILE_NAME, "secret.txt");

            assertEquals(
                    List.of("secret.txt"),
                    service.getConfiguration()
                            .policy()
                            .projects()
                            .get("project")
                            .fileNames());

            service.removeRule(PolicyScope.PROJECT, "project", RuleType.FILE_NAME, "secret.txt");

            service.removeProject("project");

            ApplicationConfiguration expected = service.getConfiguration();

            assertEquals(ProjectConfiguration.empty(), expected.projects());
            assertEquals(PolicyConfiguration.empty(), expected.policy());

            assertThrows(IllegalArgumentException.class,
                    () -> service.addRule(PolicyScope.PROJECT, "project", RuleType.FILE_NAME, "secret.txt"));

            assertEquals(expected, service.getConfiguration());
            assertTrue(Files.isDirectory(project));
        }
    }

    @Test
    void shouldRemoveUnavailableProjectAfterInitialization() throws Exception {
        Path directory = configurationDirectory();
        Path project = createProject("project");

        try (ApplicationService service = new ApplicationService(directory)) {
            service.addProject("project", project);
        }

        Files.delete(project);

        try (ApplicationService service = new ApplicationService(directory)) {
            assertEquals(Map.of("project", project.toString()), service.getConfiguration().projects().projects());

            service.removeProject("project");

            assertEquals(ProjectConfiguration.empty(), service.getConfiguration().projects());

            assertFalse(Files.exists(project));
        }
    }

    @Test
    void shouldRecoverLegacyRegistrationWithoutDiscardingPolicy() throws Exception {
        Path directory = configurationDirectory();
        Path project = createProject("project");

        try (ApplicationService service = new ApplicationService(directory)) {
            service.updatePort(availablePort());
            service.addProject("project", project);
            service.addRule(PolicyScope.PROJECT, "project", RuleType.FILE_NAME, "secret.txt");
        }

        Path file = directory.resolve("projects.json");
        Path policy = directory.resolve("policy.json");
        Path settings = directory.resolve("settings.json");
        ProjectConfigurationStore store = new ProjectConfigurationStore(file);
        ProjectConfiguration legacy = new ProjectConfiguration(Map.of("project", project.resolve(".").toString()));

        store.save(legacy);

        String originalProjects = Files.readString(file);
        String originalPolicy = Files.readString(policy);
        String originalSettings = Files.readString(settings);

        try (ApplicationService service = new ApplicationService(directory)) {
            assertEquals(legacy, service.getConfiguration().projects());

            assertThrows(IllegalArgumentException.class, service::startServer);

            assertEquals(ServerState.FAILED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            assertThrows(IllegalArgumentException.class, () -> service.removeProject("project"));

            assertEquals(originalProjects, Files.readString(file));
            assertEquals(originalPolicy, Files.readString(policy));
            assertEquals(originalSettings, Files.readString(settings));

            service.removeRule(PolicyScope.PROJECT, "project", RuleType.FILE_NAME, "secret.txt");

            service.removeProject("project");
            service.addProject("project", project);
            service.startServer();

            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(service.getConfiguration(), service.getActiveConfiguration().orElseThrow());
        }
    }

    @Test
    void shouldRejectReplacedRootAndAllowExplicitRegistration() throws Exception {
        Path directory = configurationDirectory();
        Path project = createProject("project");
        Path replacement = createProject("replacement");

        try (ApplicationService service = new ApplicationService(directory)) {
            service.updatePort(availablePort());
            service.addProject("project", project);
            service.startServer();
            service.stopServer();

            Path file = directory.resolve("projects.json");
            String original = Files.readString(file);

            Files.delete(project);
            createSymbolicLink(project, replacement);

            assertThrows(IllegalArgumentException.class, service::startServer);

            assertEquals(ServerState.FAILED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertEquals(original, Files.readString(file));

            service.removeProject("project");
            service.addProject("project", replacement);
            service.startServer();

            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(
                    replacement.toRealPath().toString(),
                    service.getActiveConfiguration().orElseThrow().projects().projects().get("project"));
        }
    }

    @Test
    void shouldRejectRedirectedParentOnRestart() throws Exception {
        Path directory = configurationDirectory();
        Path parent = createProject("parent");
        Path project = Files.createDirectory(parent.resolve("project"));
        Path replacement = createProject("replacement");

        Files.createDirectory(replacement.resolve("project"));

        try (ApplicationService service = new ApplicationService(directory)) {
            service.updatePort(availablePort());
            service.addProject("project", project);
            service.startServer();

            Path file = directory.resolve("projects.json");
            String original = Files.readString(file);

            Files.delete(project);
            Files.delete(parent);
            createSymbolicLink(parent, replacement);

            assertThrows(IllegalArgumentException.class, service::restartServer);

            assertEquals(ServerState.FAILED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertEquals(original, Files.readString(file));
        }
    }

    @Test
    void shouldRejectRedirectedConfigurationParentBeforeCreatingDirectory() throws IOException {
        Path target = createProject("target");
        Path link = tempDir.toRealPath().resolve("link");

        createSymbolicLink(link, target);

        assertInitializationFails(IOException.class, link.resolve("config"));
        assertTrue(Files.notExists(target.resolve("config")));
    }

    @Test
    void shouldRemoveProjectWithEmptyPolicy() throws Exception {
        Path directory = configurationDirectory();
        Path project = createProject("project");

        try (ApplicationService service = new ApplicationService(directory)) {
            service.addProject("project", project);

            PolicyRules global = new PolicyRules(List.of("secret.txt"), List.of(), List.of(), List.of());

            PolicyConfigurationStore store =
                    PolicyConfigurationStore.forProjectNames(Set.of("project"), directory.resolve("policy.json"));

            store.save(new PolicyConfiguration(global, Map.of("project", PolicyRules.empty())));

            service.removeProject("project");

            ApplicationConfiguration configuration = service.getConfiguration();

            assertEquals(ProjectConfiguration.empty(), configuration.projects());
            assertEquals(new PolicyConfiguration(global, Map.of()), configuration.policy());

            assertTrue(Files.isDirectory(project));
        }
    }

    @Test
    void shouldRejectRemovalOfProjectWithNonEmptyPolicy() throws Exception {
        try (ApplicationService service = new ApplicationService(configurationDirectory())) {
            Path project = createProject("project");

            service.addProject("project", project);

            service.addRule(PolicyScope.PROJECT, "project", RuleType.FILE_NAME, "secret.txt");

            ApplicationConfiguration expected = service.getConfiguration();

            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> service.removeProject("project"));

            assertEquals("project has an access policy configuration: project", exception.getMessage());
            assertEquals(expected, service.getConfiguration());
            assertTrue(Files.isDirectory(project));
        }
    }

    @Test
    void shouldPreserveConfigurationAfterInvalidUpdates() throws Exception {
        try (ApplicationService service = new ApplicationService(configurationDirectory())) {
            ApplicationConfiguration expected = service.getConfiguration();
            Path missing = tempDir.toRealPath().resolve("missing-project");

            assertThrows(IllegalArgumentException.class, () -> service.addProject("project", missing));
            assertThrows(IllegalArgumentException.class, () -> service.updatePort(0));
            assertThrows(IllegalArgumentException.class, () -> service.updatePort(65536));

            assertEquals(expected, service.getConfiguration());
            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldDetectConfigurationChangesAndClearRestartRequirement() throws Exception {
        try (ApplicationService service = new ApplicationService(configurationDirectory())) {
            service.addProject("project", createProject("project"));

            int port = availablePort();

            service.updatePort(port);

            assertFalse(service.isRestartRequired());

            service.startServer();

            ApplicationConfiguration active = service.getActiveConfiguration().orElseThrow();

            assertFalse(service.isRestartRequired());

            service.addProject("second", createProject("second"));

            assertTrue(service.isRestartRequired());

            service.removeProject("second");

            assertFalse(service.isRestartRequired());

            service.addRule(PolicyScope.GLOBAL, null, RuleType.FILE_NAME, "secret.txt");

            assertTrue(service.isRestartRequired());

            service.removeRule(PolicyScope.GLOBAL, null, RuleType.FILE_NAME, "secret.txt");

            assertFalse(service.isRestartRequired());

            service.updatePort(availablePort());

            assertTrue(service.isRestartRequired());

            service.updatePort(port);

            assertFalse(service.isRestartRequired());

            assertEquals(active, service.getActiveConfiguration().orElseThrow());
            assertEquals(ServerState.RUNNING, service.getServerState());

            service.stopServer();

            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldApplySavedConfigurationAfterServerRestart() throws Exception {
        try (ApplicationService service = new ApplicationService(configurationDirectory())) {
            service.addProject("project", createProject("project"));

            int initialPort = availablePort();

            service.updatePort(initialPort);
            service.startServer();

            ApplicationConfiguration initial = service.getActiveConfiguration().orElseThrow();

            service.addProject("second", createProject("second"));

            service.addRule(PolicyScope.GLOBAL, null, RuleType.FILE_NAME, "secret.txt");

            int updatedPort = availablePort();

            service.updatePort(updatedPort);

            assertTrue(service.isRestartRequired());

            assertEquals(initial, service.getActiveConfiguration().orElseThrow());
            assertEquals(initialPort, service.getLocalPort());

            ApplicationConfiguration expected = service.getConfiguration();

            service.restartServer();

            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(updatedPort, service.getLocalPort());
            assertEquals(expected, service.getActiveConfiguration().orElseThrow());

            assertFalse(service.isRestartRequired());

            assertEquals(1, initial.projects().projects().size());
            assertEquals(PolicyConfiguration.empty(), initial.policy());
        }
    }

    @Test
    void shouldRecoverAfterFailedServerRestart() throws Exception {
        try (ApplicationService service = new ApplicationService(configurationDirectory())) {
            Path project = createProject("project");

            service.addProject("project", project);
            service.updatePort(availablePort());
            service.startServer();

            service.removeProject("project");

            assertTrue(service.isRestartRequired());

            assertThrows(IllegalArgumentException.class, service::restartServer);

            assertEquals(ServerState.FAILED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertFalse(service.isRestartRequired());

            service.addProject("project", project);

            service.startServer();

            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(service.getConfiguration(), service.getActiveConfiguration().orElseThrow());

            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldRejectServerStartWithoutRegisteredProjects() throws Exception {
        try (ApplicationService service = new ApplicationService(configurationDirectory())) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, service::startServer);

            assertEquals("projects must not be empty", exception.getMessage());
            assertEquals(ServerState.FAILED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            assertEquals(ProjectConfiguration.empty(), service.getConfiguration().projects());
        }
    }

    @Test
    void shouldRetainConcurrentProjectAdditions() throws Exception {
        Path first = createProject("first");
        Path second = createProject("second");
        CountDownLatch start = new CountDownLatch(1);

        try (ApplicationService service = new ApplicationService(configurationDirectory());

                ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Void> firstAddition = executor.submit(() -> {
                start.await();
                service.addProject("first", first);
                return null;
            });

            Future<Void> secondAddition = executor.submit(() -> {
                start.await();
                service.addProject("second", second);
                return null;
            });

            start.countDown();

            firstAddition.get(10, TimeUnit.SECONDS);
            secondAddition.get(10, TimeUnit.SECONDS);

            assertEquals(
                    Map.of("first", first.toString(), "second", second.toString()),
                    service.getConfiguration().projects().projects());
        }
    }

    private void assertInitializationFails(Class<? extends Throwable> exceptionType, Path directory) {
        assertThrows(exceptionType, () -> {
            try (ApplicationService service = new ApplicationService(directory)) {
                fail("Unexpected successful application initialization: " + service.getServerState());
            }
        });
    }

    private void assertOnlyFile(Path directory, Path file) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    private Path configurationDirectory() throws IOException {
        return tempDir.toRealPath().resolve("config");
    }

    private Path createProject(String name) throws IOException {
        return Files.createDirectory(tempDir.toRealPath().resolve(name));
    }

    private void createSymbolicLink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | IOException | SecurityException exception) {
            assumeTrue(false, "Symbolic links are not available: " + exception.getClass().getSimpleName());
        }
    }

    private int availablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
            return socket.getLocalPort();
        }
    }
}

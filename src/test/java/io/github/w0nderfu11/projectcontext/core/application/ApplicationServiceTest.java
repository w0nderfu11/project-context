package io.github.w0nderfu11.projectcontext.core.application;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettings;
import io.github.w0nderfu11.projectcontext.core.security.PolicyScope;
import io.github.w0nderfu11.projectcontext.core.security.RuleType;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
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

import static org.junit.jupiter.api.Assertions.*;

class ApplicationServiceTest {

    private static final String HOST = "127.0.0.1";

    @TempDir
    Path tempDir;

    @Test
    void shouldInitializeDefaultConfigurationOnFirstLaunch()
            throws Exception {

        Path directory = configurationDirectory();

        assertFalse(Files.exists(directory));

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            ApplicationConfiguration configuration =
                    service.getConfiguration();

            assertEquals(
                    ProjectConfiguration.empty(),
                    configuration.projects()
            );

            assertEquals(
                    PolicyConfiguration.empty(),
                    configuration.policy()
            );

            assertEquals(
                    ApplicationSettings.defaults(),
                    configuration.settings()
            );

            assertTrue(Files.isRegularFile(
                    directory.resolve("projects.json")
            ));

            assertTrue(Files.isRegularFile(
                    directory.resolve("policy.json")
            ));

            assertTrue(Files.isRegularFile(
                    directory.resolve("settings.json")
            ));

            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldPreserveExistingConfigurationOnInitialization()
            throws Exception {

        Path directory = configurationDirectory();
        Path project = createProject("project");

        ApplicationConfiguration expected;

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            service.addProject("project", project);

            service.addRule(
                    PolicyScope.PROJECT,
                    "project",
                    RuleType.FILE_NAME,
                    "secret.txt"
            );

            service.updatePort(9000);

            expected = service.getConfiguration();
        }

        byte[] projects = Files.readAllBytes(
                directory.resolve("projects.json")
        );

        byte[] policy = Files.readAllBytes(
                directory.resolve("policy.json")
        );

        byte[] settings = Files.readAllBytes(
                directory.resolve("settings.json")
        );

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            assertEquals(expected, service.getConfiguration());

            assertArrayEquals(
                    projects,
                    Files.readAllBytes(directory.resolve("projects.json"))
            );

            assertArrayEquals(
                    policy,
                    Files.readAllBytes(directory.resolve("policy.json"))
            );

            assertArrayEquals(
                    settings,
                    Files.readAllBytes(directory.resolve("settings.json"))
            );
        }
    }

    @Test
    void shouldRejectMissingPolicyConfiguration()
            throws Exception {

        Path directory = configurationDirectory();

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            service.addProject(
                    "project",
                    createProject("project")
            );
        }

        Path policy = directory.resolve("policy.json");
        Path projects = directory.resolve("projects.json");

        byte[] originalProjects = Files.readAllBytes(projects);

        Files.delete(policy);

        assertInitializationFails(
                IOException.class,
                directory
        );

        assertFalse(Files.exists(policy));

        assertArrayEquals(
                originalProjects,
                Files.readAllBytes(projects)
        );
    }

    @Test
    void shouldRejectMissingProjectConfiguration()
            throws Exception {

        Path directory = configurationDirectory();

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            service.addRule(
                    PolicyScope.GLOBAL,
                    null,
                    RuleType.FILE_NAME,
                    "secret.txt"
            );
        }

        Path projects = directory.resolve("projects.json");
        Path policy = directory.resolve("policy.json");

        byte[] originalPolicy = Files.readAllBytes(policy);

        Files.delete(projects);

        assertInitializationFails(
                IOException.class,
                directory
        );

        assertFalse(Files.exists(projects));

        assertArrayEquals(
                originalPolicy,
                Files.readAllBytes(policy)
        );
    }

    @Test
    void shouldRejectMalformedPolicyWithoutReplacingIt()
            throws Exception {

        Path directory = configurationDirectory();

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            assertEquals(
                    PolicyConfiguration.empty(),
                    service.getConfiguration().policy()
            );
        }

        Path policy = directory.resolve("policy.json");

        Files.writeString(policy, "{");

        assertInitializationFails(
                IOException.class,
                directory
        );

        assertEquals("{", Files.readString(policy));
    }

    @Test
    void shouldRejectInvalidSettingsWithoutReplacingThem()
            throws Exception {

        Path directory = configurationDirectory();

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            assertEquals(
                    ApplicationSettings.defaults(),
                    service.getConfiguration().settings()
            );
        }

        Path settings = directory.resolve("settings.json");

        String invalidSettings = "{\"port\": 0}";

        Files.writeString(settings, invalidSettings);

        assertInitializationFails(
                IOException.class,
                directory
        );

        assertEquals(
                invalidSettings,
                Files.readString(settings)
        );
    }

    @Test
    void shouldRejectInvalidConfigurationDirectory()
            throws IOException {

        Path directory = tempDir.toRealPath();

        Path file = Files.createFile(
                directory.resolve("config.txt")
        );

        assertInitializationFails(
                NullPointerException.class,
                null
        );

        assertInitializationFails(
                IOException.class,
                file
        );

        assertInitializationFails(
                IllegalArgumentException.class,
                directory.resolve("..").resolve("config")
        );
    }

    @Test
    void shouldUseCurrentProjectNamesForPolicyOperations()
            throws Exception {

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory())) {

            Path project = createProject("project");

            service.addProject("project", project);

            service.addRule(
                    PolicyScope.PROJECT,
                    "project",
                    RuleType.FILE_NAME,
                    "secret.txt"
            );

            assertEquals(
                    List.of("secret.txt"),
                    service.getConfiguration()
                            .policy()
                            .projects()
                            .get("project")
                            .fileNames()
            );

            service.removeRule(
                    PolicyScope.PROJECT,
                    "project",
                    RuleType.FILE_NAME,
                    "secret.txt"
            );

            service.removeProject("project");

            ApplicationConfiguration expected =
                    service.getConfiguration();

            assertEquals(
                    ProjectConfiguration.empty(),
                    expected.projects()
            );

            assertEquals(
                    PolicyConfiguration.empty(),
                    expected.policy()
            );

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.addRule(
                            PolicyScope.PROJECT,
                            "project",
                            RuleType.FILE_NAME,
                            "secret.txt"
                    )
            );

            assertEquals(expected, service.getConfiguration());
            assertTrue(Files.isDirectory(project));
        }
    }

    @Test
    void shouldRemoveUnavailableProjectAfterInitialization()
            throws Exception {

        Path directory = configurationDirectory();
        Path project = createProject("project");

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            service.addProject("project", project);
        }

        Files.delete(project);

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            assertEquals(
                    Map.of("project", project.toString()),
                    service.getConfiguration().projects().projects()
            );

            service.removeProject("project");

            assertEquals(
                    ProjectConfiguration.empty(),
                    service.getConfiguration().projects()
            );

            assertFalse(Files.exists(project));
        }
    }

    @Test
    void shouldRemoveProjectWithEmptyPolicy()
            throws Exception {

        Path directory = configurationDirectory();
        Path project = createProject("project");

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            service.addProject("project", project);

            PolicyRules global = new PolicyRules(
                    List.of("secret.txt"),
                    List.of(),
                    List.of(),
                    List.of()
            );

            PolicyConfigurationStore store =
                    PolicyConfigurationStore.forProjectNames(
                            Set.of("project"),
                            directory.resolve("policy.json")
                    );

            store.save(
                    new PolicyConfiguration(
                            global,
                            Map.of("project", PolicyRules.empty())
                    )
            );

            service.removeProject("project");

            ApplicationConfiguration configuration =
                    service.getConfiguration();

            assertEquals(
                    ProjectConfiguration.empty(),
                    configuration.projects()
            );

            assertEquals(
                    new PolicyConfiguration(global, Map.of()),
                    configuration.policy()
            );

            assertTrue(Files.isDirectory(project));
        }
    }

    @Test
    void shouldRejectRemovalOfProjectWithNonEmptyPolicy()
            throws Exception {

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory())) {

            Path project = createProject("project");

            service.addProject("project", project);

            service.addRule(
                    PolicyScope.PROJECT,
                    "project",
                    RuleType.FILE_NAME,
                    "secret.txt"
            );

            ApplicationConfiguration expected =
                    service.getConfiguration();

            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> service.removeProject("project")
            );

            assertEquals(
                    "project has an access policy configuration: project",
                    exception.getMessage()
            );

            assertEquals(expected, service.getConfiguration());
            assertTrue(Files.isDirectory(project));
        }
    }

    @Test
    void shouldPreserveConfigurationAfterInvalidUpdates()
            throws Exception {

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory())) {

            ApplicationConfiguration expected =
                    service.getConfiguration();

            Path missing = tempDir.toRealPath()
                    .resolve("missing-project");

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.addProject("project", missing)
            );

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.updatePort(0)
            );

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.updatePort(65536)
            );

            assertEquals(expected, service.getConfiguration());
            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldDetectConfigurationChangesAndClearRestartRequirement()
            throws Exception {

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory())) {

            service.addProject(
                    "project",
                    createProject("project")
            );

            int port = availablePort();

            service.updatePort(port);

            assertFalse(service.isRestartRequired());

            service.startServer();

            ApplicationConfiguration active =
                    service.getActiveConfiguration().orElseThrow();

            assertFalse(service.isRestartRequired());

            service.addProject(
                    "second",
                    createProject("second")
            );

            assertTrue(service.isRestartRequired());

            service.removeProject("second");

            assertFalse(service.isRestartRequired());

            service.addRule(
                    PolicyScope.GLOBAL,
                    null,
                    RuleType.FILE_NAME,
                    "secret.txt"
            );

            assertTrue(service.isRestartRequired());

            service.removeRule(
                    PolicyScope.GLOBAL,
                    null,
                    RuleType.FILE_NAME,
                    "secret.txt"
            );

            assertFalse(service.isRestartRequired());

            service.updatePort(availablePort());

            assertTrue(service.isRestartRequired());

            service.updatePort(port);

            assertFalse(service.isRestartRequired());

            assertEquals(
                    active,
                    service.getActiveConfiguration().orElseThrow()
            );

            assertEquals(ServerState.RUNNING, service.getServerState());

            service.stopServer();

            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldApplySavedConfigurationAfterServerRestart()
            throws Exception {

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory())) {

            service.addProject(
                    "project",
                    createProject("project")
            );

            int initialPort = availablePort();

            service.updatePort(initialPort);
            service.startServer();

            ApplicationConfiguration initial =
                    service.getActiveConfiguration().orElseThrow();

            service.addProject(
                    "second",
                    createProject("second")
            );

            service.addRule(
                    PolicyScope.GLOBAL,
                    null,
                    RuleType.FILE_NAME,
                    "secret.txt"
            );

            int updatedPort = availablePort();

            service.updatePort(updatedPort);

            assertTrue(service.isRestartRequired());

            assertEquals(
                    initial,
                    service.getActiveConfiguration().orElseThrow()
            );

            assertEquals(initialPort, service.getLocalPort());

            ApplicationConfiguration expected =
                    service.getConfiguration();

            service.restartServer();

            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(updatedPort, service.getLocalPort());

            assertEquals(
                    expected,
                    service.getActiveConfiguration().orElseThrow()
            );

            assertFalse(service.isRestartRequired());

            assertEquals(1, initial.projects().projects().size());
            assertEquals(
                    PolicyConfiguration.empty(),
                    initial.policy()
            );
        }
    }

    @Test
    void shouldRecoverAfterFailedServerRestart()
            throws Exception {

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory())) {

            Path project = createProject("project");

            service.addProject("project", project);
            service.updatePort(availablePort());
            service.startServer();

            service.removeProject("project");

            assertTrue(service.isRestartRequired());

            assertThrows(
                    IllegalArgumentException.class,
                    service::restartServer
            );

            assertEquals(ServerState.FAILED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertFalse(service.isRestartRequired());

            service.addProject("project", project);

            service.startServer();

            assertEquals(ServerState.RUNNING, service.getServerState());

            assertEquals(
                    service.getConfiguration(),
                    service.getActiveConfiguration().orElseThrow()
            );

            assertFalse(service.isRestartRequired());
        }
    }

    @Test
    void shouldRejectServerStartWithoutRegisteredProjects()
            throws Exception {

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory())) {

            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    service::startServer
            );

            assertEquals(
                    "projects must not be empty",
                    exception.getMessage()
            );

            assertEquals(ServerState.FAILED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            assertEquals(
                    ProjectConfiguration.empty(),
                    service.getConfiguration().projects()
            );
        }
    }

    @Test
    void shouldRetainConcurrentProjectAdditions()
            throws Exception {

        Path first = createProject("first");
        Path second = createProject("second");

        CountDownLatch start = new CountDownLatch(1);

        try (ApplicationService service =
                     new ApplicationService(configurationDirectory());

             ExecutorService executor =
                     Executors.newFixedThreadPool(2)) {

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
                    Map.of(
                            "first", first.toString(),
                            "second", second.toString()
                    ),
                    service.getConfiguration().projects().projects()
            );
        }
    }

    private void assertInitializationFails(
            Class<? extends Throwable> exceptionType,
            Path directory
    ) {
        assertThrows(
                exceptionType,
                () -> {
                    try (ApplicationService service =
                                 new ApplicationService(directory)) {

                        fail(
                                "Unexpected successful application initialization: "
                                        + service.getServerState()
                        );
                    }
                }
        );
    }

    private Path configurationDirectory() throws IOException {
        return tempDir.toRealPath().resolve("config");
    }

    private Path createProject(String name) throws IOException {
        return Files.createDirectory(
                tempDir.toRealPath().resolve(name)
        );
    }

    private int availablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(
                0,
                1,
                InetAddress.getByName(HOST)
        )) {
            return socket.getLocalPort();
        }
    }
}
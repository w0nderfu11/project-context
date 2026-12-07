package io.github.w0nderfu11.projectcontext.core.server;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static io.github.w0nderfu11.projectcontext.core.server.McpTestClient.callTool;
import static io.github.w0nderfu11.projectcontext.core.server.McpTestClient.callToolResult;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerLifecycleServiceTest {

    private static final String HOST = "127.0.0.1";

    private static final String EMPTY_POLICY = """
            {
              "global": {
                "fileNames": [],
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
    void shouldHaveStoppedInitialState() throws Exception {
        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory())) {

            assertEquals(
                    ServerState.STOPPED,
                    service.getState()
            );

            assertEquals(-1, service.localPort());
        }
    }

    @Test
    void shouldStartAndStopServer() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertTrue(service.localPort() > 0);

            service.stop();

            assertEquals(
                    ServerState.STOPPED,
                    service.getState()
            );

            assertEquals(-1, service.localPort());
        }
    }

    @Test
    void shouldAllowRepeatedStop() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);
            service.stop();
            service.stop();

            assertEquals(
                    ServerState.STOPPED,
                    service.getState()
            );

            assertEquals(-1, service.localPort());
        }
    }

    @Test
    void shouldStartAgainOnSamePortAfterStop() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            int port = service.localPort();

            service.stop();
            service.start(port);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldRejectStartWhenServerIsAlreadyRunning() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            int port = service.localPort();

            assertThrows(
                    IllegalStateException.class,
                    () -> service.start(0)
            );

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldRecoverAfterPortBindingFailure() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            int port;

            try (ServerSocket socket = new ServerSocket(
                    0,
                    1,
                    InetAddress.getByName(HOST)
            )) {

                port = socket.getLocalPort();

                assertThrows(
                        Exception.class,
                        () -> service.start(port)
                );

                assertEquals(
                        ServerState.FAILED,
                        service.getState()
                );

                assertEquals(-1, service.localPort());
            }

            service.start(port);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldRecoverAfterMissingConfiguration() throws Exception {
        Path configurationDirectory = configurationDirectory();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            assertThrows(
                    IOException.class,
                    () -> service.start(0)
            );

            assertEquals(
                    ServerState.FAILED,
                    service.getState()
            );

            assertEquals(-1, service.localPort());

            prepareConfiguration();

            service.start(0);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertTrue(service.localPort() > 0);
        }
    }

    @Test
    void shouldRejectInvalidRestartPortWithoutStoppingServer()
            throws Exception {

        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            int port = service.localPort();

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.restart(65536)
            );

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldReloadConfigurationOnlyAfterRestart() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        Path project = tempDir.resolve("project").toRealPath();

        Path secretFile = Files.writeString(
                project.resolve("secret.txt"),
                "secret content"
        ).toRealPath();

        Path publicFile = Files.writeString(
                project.resolve("public.txt"),
                "public content"
        ).toRealPath();

        Path secondProject = Files.createDirectory(
                tempDir.toRealPath().resolve("second-project")
        ).toRealPath();;

        Map<String, Object> secretArguments = Map.of(
                "projectName", "project",
                "filePath", secretFile.toString()
        );

        Map<String, Object> publicArguments = Map.of(
                "projectName", "project",
                "filePath", publicFile.toString()
        );

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            int port = service.localPort();

            JsonNode initialProjects = callTool(
                    port,
                    "list_projects"
            );

            assertEquals(
                    1,
                    initialProjects.required("projects").size()
            );

            assertEquals(
                    "project",
                    initialProjects.requiredAt("/projects/0").textValue()
            );

            assertEquals(
                    "secret content",
                    callTool(
                            port,
                            "read_file",
                            secretArguments
                    ).required("content").textValue()
            );

            ProjectConfigurationStore store =
                    new ProjectConfigurationStore(
                            configurationDirectory.resolve("projects.json")
                    );

            store.save(
                    new ProjectConfiguration(
                            Map.of(
                                    "project",
                                    tempDir.resolve("project").toString(),
                                    "second",
                                    secondProject.toString()
                            )
                    )
            );

            Files.writeString(
                    configurationDirectory.resolve("policy.json"),
                    EMPTY_POLICY.replace(
                            "\"fileNames\": []",
                            "\"fileNames\": [\"secret.txt\"]"
                    )
            );

            JsonNode activeProjects = callTool(
                    port,
                    "list_projects"
            );

            JsonNode activePolicy = callTool(
                    port,
                    "get_access_policy"
            );

            assertEquals(
                    1,
                    activeProjects.required("projects").size()
            );

            assertTrue(
                    activePolicy.requiredAt("/global/fileNames").isEmpty()
            );

            assertEquals(
                    "secret content",
                    callTool(
                            port,
                            "read_file",
                            secretArguments
                    ).required("content").textValue()
            );

            service.restart(port);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertEquals(port, service.localPort());

            JsonNode updatedProjects = callTool(
                    port,
                    "list_projects"
            );

            JsonNode updatedPolicy = callTool(
                    port,
                    "get_access_policy"
            );

            assertEquals(
                    2,
                    updatedProjects.required("projects").size()
            );

            assertEquals(
                    "project",
                    updatedProjects.requiredAt("/projects/0").textValue()
            );

            assertEquals(
                    "second",
                    updatedProjects.requiredAt("/projects/1").textValue()
            );

            assertEquals(
                    "secret.txt",
                    updatedPolicy.requiredAt("/global/fileNames/0").textValue()
            );

            JsonNode deniedResult = callToolResult(
                    port,
                    "read_file",
                    secretArguments
            );

            assertTrue(
                    deniedResult.required("isError").booleanValue()
            );

            assertFalse(
                    deniedResult.hasNonNull("structuredContent")
            );

            assertEquals(
                    "Access denied by GLOBAL FILE_NAME rule: secret.txt",
                    deniedResult.requiredAt("/content/0/text").textValue()
            );

            assertFalse(
                    deniedResult.toString().contains("secret content")
            );

            assertEquals(
                    "public content",
                    callTool(
                            port,
                            "read_file",
                            publicArguments
                    ).required("content").textValue()
            );
        }
    }

    @Test
    void shouldFailRestartWhenConfigurationIsInvalid() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            int port = service.localPort();

            Files.writeString(
                    configurationDirectory.resolve("policy.json"),
                    "{"
            );

            assertThrows(
                    IOException.class,
                    () -> service.restart(port)
            );

            assertEquals(
                    ServerState.FAILED,
                    service.getState()
            );

            assertEquals(-1, service.localPort());

            Files.writeString(
                    configurationDirectory.resolve("policy.json"),
                    EMPTY_POLICY
            );

            service.start(port);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldAllowOnlyOneConcurrentStart() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory);
             ExecutorService executor =
                     Executors.newFixedThreadPool(2)) {

            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);

            Future<Boolean> first = executor.submit(
                    () -> startConcurrently(service, ready, start)
            );

            Future<Boolean> second = executor.submit(
                    () -> startConcurrently(service, ready, start)
            );

            try {
                assertTrue(
                        ready.await(5, TimeUnit.SECONDS)
                );
            } finally {
                start.countDown();
            }

            boolean firstStarted = first.get(
                    10,
                    TimeUnit.SECONDS
            );

            boolean secondStarted = second.get(
                    10,
                    TimeUnit.SECONDS
            );

            assertTrue(firstStarted ^ secondStarted);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertTrue(service.localPort() > 0);
        }
    }

    @Test
    void shouldReleaseJoinAfterServerStop() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory);
             ExecutorService executor =
                     Executors.newFixedThreadPool(2)) {

            service.start(0);

            CountDownLatch ready = new CountDownLatch(1);

            Future<Void> joined = executor.submit(() -> {
                ready.countDown();
                service.join();
                return null;
            });

            try {
                assertTrue(
                        ready.await(5, TimeUnit.SECONDS)
                );

                assertThrows(
                        TimeoutException.class,
                        () -> joined.get(
                                200,
                                TimeUnit.MILLISECONDS
                        )
                );

                Future<Void> stopped = executor.submit(() -> {
                    service.stop();
                    return null;
                });

                try {
                    stopped.get(
                            10,
                            TimeUnit.SECONDS
                    );

                    joined.get(
                            10,
                            TimeUnit.SECONDS
                    );

                    assertEquals(
                            ServerState.STOPPED,
                            service.getState()
                    );

                    assertEquals(-1, service.localPort());

                } finally {
                    if (!stopped.isDone()) {
                        stopped.cancel(true);
                    }
                }

            } finally {
                if (!joined.isDone()) {
                    joined.cancel(true);
                }
            }
        }
    }

    @Test
    void shouldReleasePortAfterClose() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        int port;

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            port = service.localPort();

            assertTrue(port > 0);
        }

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(port);

            assertEquals(
                    ServerState.RUNNING,
                    service.getState()
            );

            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldStopServerRuntimeOnJvmShutdown() throws Exception {
        Path configurationDirectory = prepareConfiguration();
        Path output = tempDir.resolve("shutdown.log");

        Process process = new ProcessBuilder(
                ProcessHandle.current().info().command().orElseThrow(),
                "-cp",
                System.getProperty("java.class.path"),
                ShutdownProcess.class.getName(),
                configurationDirectory.toString()
        )
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();

        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS));

            String log = Files.readString(output);
            assertEquals(0, process.exitValue(), log);
            assertTrue(log.contains("Server runtime stopped"), log);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                assertTrue(process.waitFor(5, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    void shouldPublishActiveConfigurationOnlyAfterSuccessfulStart()
            throws Exception {

        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            assertTrue(service.getActiveConfiguration().isEmpty());

            service.start(0);

            ApplicationConfiguration active =
                    service.getActiveConfiguration().orElseThrow();

            ProjectConfigurationStore store =
                    new ProjectConfigurationStore(
                            configurationDirectory.resolve("projects.json")
                    );

            assertEquals(store.load(), active.projects());

            assertTrue(active.policy().global().fileNames().isEmpty());
            assertTrue(active.policy().projects().isEmpty());

            assertEquals(
                    service.localPort(),
                    active.settings().port()
            );

            service.stop();

            assertTrue(service.getActiveConfiguration().isEmpty());
        }
    }

    @Test
    void shouldPreserveActiveConfigurationUntilRestart()
            throws Exception {

        Path configurationDirectory = prepareConfiguration();

        Path secondProject = Files.createDirectory(
                tempDir.toRealPath().resolve("second-project")
        );

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            int port = service.localPort();

            ApplicationConfiguration initial =
                    service.getActiveConfiguration().orElseThrow();

            ProjectConfigurationStore store =
                    new ProjectConfigurationStore(
                            configurationDirectory.resolve("projects.json")
                    );

            ProjectConfiguration updatedProjects =
                    new ProjectConfiguration(
                            Map.of(
                                    "project",
                                    initial.projects().projects().get("project"),
                                    "second",
                                    secondProject.toString()
                            )
                    );

            store.save(updatedProjects);

            Files.writeString(
                    configurationDirectory.resolve("policy.json"),
                    EMPTY_POLICY.replace(
                            "\"fileNames\": []",
                            "\"fileNames\": [\"secret.txt\"]"
                    )
            );

            assertEquals(
                    initial,
                    service.getActiveConfiguration().orElseThrow()
            );

            service.restart(port);

            ApplicationConfiguration updated =
                    service.getActiveConfiguration().orElseThrow();

            assertEquals(updatedProjects, updated.projects());

            assertEquals(
                    List.of("secret.txt"),
                    updated.policy().global().fileNames()
            );

            assertEquals(port, updated.settings().port());

            assertEquals(1, initial.projects().projects().size());
            assertTrue(initial.policy().global().fileNames().isEmpty());
        }
    }

    @Test
    void shouldClearActiveConfigurationAfterFailedRestart()
            throws Exception {

        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service =
                     new ServerLifecycleService(configurationDirectory)) {

            service.start(0);

            int port = service.localPort();

            assertTrue(service.getActiveConfiguration().isPresent());

            Path policyFile =
                    configurationDirectory.resolve("policy.json");

            Files.writeString(policyFile, "{");

            assertThrows(
                    IOException.class,
                    () -> service.restart(port)
            );

            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            Files.writeString(policyFile, EMPTY_POLICY);

            service.start(port);

            assertEquals(ServerState.RUNNING, service.getState());
            assertTrue(service.getActiveConfiguration().isPresent());

            assertEquals(
                    port,
                    service.getActiveConfiguration()
                            .orElseThrow()
                            .settings()
                            .port()
            );
        }
    }

    private Path prepareConfiguration() throws IOException {
        Path configurationDirectory = configurationDirectory();

        Path project = Files.createDirectories(
                tempDir.resolve("project")
        );

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(
                        configurationDirectory.resolve("projects.json")
                );

        store.save(
                new ProjectConfiguration(
                        Map.of(
                                "project",
                                project.toString()
                        )
                )
        );

        Files.writeString(
                configurationDirectory.resolve("policy.json"),
                EMPTY_POLICY
        );

        return configurationDirectory;
    }

    private Path configurationDirectory() throws IOException {
        return Files.createDirectories(
                tempDir.toRealPath().resolve("config")
        );
    }

    private static boolean startConcurrently(
            ServerLifecycleService service,
            CountDownLatch ready,
            CountDownLatch start
    ) throws Exception {

        ready.countDown();

        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new TimeoutException(
                    "Concurrent start was not released"
            );
        }

        try {
            service.start(0);
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    static final class ShutdownProcess {

        public static void main(String[] args) throws Exception {
            try (ServerLifecycleService service =
                         new ServerLifecycleService(Path.of(args[0]))) {

                service.start(0);
                System.exit(0);
            }
        }
    }
}

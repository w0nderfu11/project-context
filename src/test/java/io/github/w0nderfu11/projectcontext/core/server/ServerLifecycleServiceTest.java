package io.github.w0nderfu11.projectcontext.core.server;

import static io.github.w0nderfu11.projectcontext.core.server.McpTestClient.callTool;
import static io.github.w0nderfu11.projectcontext.core.server.McpTestClient.callToolResult;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory())) {
            assertEquals(ServerState.STOPPED, service.getState());
            assertEquals(-1, service.localPort());
        }
    }

    @Test
    void shouldStartAndStopServer() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            assertEquals(ServerState.RUNNING, service.getState());

            assertTrue(service.localPort() > 0);

            service.stop();

            assertEquals(ServerState.STOPPED, service.getState());
            assertEquals(-1, service.localPort());
        }
    }

    @Test
    void shouldAllowRepeatedStop() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);
            service.stop();
            service.stop();

            assertEquals(ServerState.STOPPED, service.getState());
            assertEquals(-1, service.localPort());
        }
    }

    @Test
    void shouldStartAgainOnSamePortAfterStop() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            int port = service.localPort();

            service.stop();
            service.start(port);

            assertEquals(ServerState.RUNNING, service.getState());
            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldRejectStartWhenServerIsAlreadyRunning() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            int port = service.localPort();

            assertThrows(IllegalStateException.class, () -> service.start(0));

            assertEquals(ServerState.RUNNING, service.getState());
            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldRecoverAfterPortBindingFailure() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            int port;

            try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
                port = socket.getLocalPort();

                assertThrows(Exception.class, () -> service.start(port));

                assertEquals(ServerState.FAILED, service.getState());
                assertEquals(-1, service.localPort());
            }

            service.start(port);

            assertEquals(ServerState.RUNNING, service.getState());
            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldRecoverAfterMissingConfiguration() throws Exception {
        Path configurationDirectory = configurationDirectory();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            assertThrows(IOException.class, () -> service.start(0));

            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());

            prepareConfiguration();

            service.start(0);

            assertEquals(ServerState.RUNNING, service.getState());

            assertTrue(service.localPort() > 0);
        }
    }

    @Test
    void shouldRejectInvalidRestartPortWithoutStoppingServer() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            int port = service.localPort();

            assertThrows(IllegalArgumentException.class, () -> service.restart(65536));

            assertEquals(ServerState.RUNNING, service.getState());
            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldReloadConfigurationOnlyAfterRestart() throws Exception {
        Path configurationDirectory = prepareConfiguration();
        Path project = tempDir.resolve("project").toRealPath();
        Path secretFile = Files.writeString(project.resolve("secret.txt"), "secret content").toRealPath();
        Path publicFile = Files.writeString(project.resolve("public.txt"), "public content").toRealPath();
        Path secondProject = Files.createDirectory(tempDir.toRealPath().resolve("second-project")).toRealPath();
        Map<String, Object> secretArguments = Map.of("projectName", "project", "filePath", secretFile.toString());
        Map<String, Object> publicArguments = Map.of("projectName", "project", "filePath", publicFile.toString());

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            int port = service.localPort();

            JsonNode initialProjects = callTool(port, "list_projects");

            assertEquals(1, initialProjects.required("projects").size());
            assertEquals("project", initialProjects.requiredAt("/projects/0").textValue());

            assertEquals(
                    "secret content", callTool(port, "read_file", secretArguments).required("content").textValue());

            ProjectConfigurationStore store =
                    new ProjectConfigurationStore(configurationDirectory.resolve("projects.json"));

            store.save(
                    new ProjectConfiguration(Map.of("project", project.toString(), "second",
                            secondProject.toString())));

            Files.writeString(
                    configurationDirectory.resolve("policy.json"),
                    EMPTY_POLICY.replace("\"fileNames\": []", "\"fileNames\": [\"secret.txt\"]"));

            JsonNode activeProjects = callTool(port, "list_projects");
            JsonNode activePolicy = callTool(port, "get_access_policy");

            assertEquals(1, activeProjects.required("projects").size());

            assertTrue(activePolicy.requiredAt("/global/fileNames").isEmpty());

            assertEquals(
                    "secret content", callTool(port, "read_file", secretArguments).required("content").textValue());

            service.restart(port);

            assertEquals(ServerState.RUNNING, service.getState());
            assertEquals(port, service.localPort());

            JsonNode updatedProjects = callTool(port, "list_projects");
            JsonNode updatedPolicy = callTool(port, "get_access_policy");

            assertEquals(2, updatedProjects.required("projects").size());
            assertEquals("project", updatedProjects.requiredAt("/projects/0").textValue());
            assertEquals("second", updatedProjects.requiredAt("/projects/1").textValue());
            assertEquals("secret.txt", updatedPolicy.requiredAt("/global/fileNames/0").textValue());

            JsonNode deniedResult = callToolResult(port, "read_file", secretArguments);

            assertTrue(deniedResult.required("isError").booleanValue());

            assertFalse(deniedResult.hasNonNull("structuredContent"));

            assertEquals("Access denied by GLOBAL FILE_NAME rule: secret.txt",
                    deniedResult.requiredAt("/content/0/text").textValue());

            assertFalse(deniedResult.toString().contains("secret content"));

            assertEquals(
                    "public content", callTool(port, "read_file", publicArguments).required("content").textValue());
        }
    }

    @Test
    void shouldRejectCaseDistinctSiblingAcrossFileToolsOverHttp() throws Exception {
        Path directory = prepareConfiguration();
        Path project = tempDir.toRealPath().resolve("project");
        Path sibling = project.resolveSibling("Project");

        assumeTrue(Files.notExists(sibling), "Case-sensitive directory required");

        Files.createDirectory(sibling);

        Path inside = Files.createDirectory(project.resolve("nested"));
        Path outside = Files.createDirectory(sibling.resolve("nested"));
        Path registered = Files.writeString(inside.resolve("marker.txt"), "registered marker");
        Path external = Files.writeString(outside.resolve("marker.txt"), "external marker");

        try (ServerLifecycleService service = new ServerLifecycleService(directory)) {
            service.start(0);

            int port = service.localPort();

            assertEquals(
                    "registered marker",
                    callTool(port, "read_file",
                            Map.of("projectName", "project", "filePath",
                                    registered.toString())).required("content").textValue());

            Map<String, Object> file = Map.of("projectName", "project", "filePath", external.toString());

            assertDenied(port, "read_file", file);
            assertDenied(port, "get_file_metadata", file);

            assertDenied(port, "read_file_range",
                    Map.of("projectName", "project", "filePath", external.toString(), "startLine", 1, "endLine", 1));

            assertDenied(
                    port, "get_current_tree", Map.of("projectName", "project", "directoryPath", sibling.toString()));

            assertDenied(
                    port,
                    "search",
                    Map.of(
                            "projectName", "project",
                            "directoryPath", outside.toString(),
                            "fileName", "marker",
                            "extension", "txt"));

            assertDenied(
                    port,
                    "search_content",
                    Map.of(
                            "projectName", "project",
                            "directoryPath", outside.toString(),
                            "query", "marker",
                            "extensions", List.of("txt")));

            JsonNode files = callTool(
                    port, "read_files", Map.of("projectName", "project", "filePaths", List.of(external.toString())));

            JsonNode ranges = callTool(
                    port,
                    "read_file_ranges",
                    Map.of(
                            "projectName", "project",
                            "ranges", List.of(Map.of("filePath", external.toString(), "startLine", 1, "endLine", 1))));

            for (JsonNode batch : List.of(files, ranges)) {
                JsonNode item = batch.requiredAt("/results/0");

                assertTrue(item.required("content").isNull());
                assertEquals("Unable to read the requested file", item.required("error").textValue());
                assertFalse(batch.toString().contains("external marker"));
            }
        }
    }

    @Test
    void shouldKeepOriginalTargetAfterRegistrationLinkChanges() throws Exception {
        Path directory = configurationDirectory();
        Path root = tempDir.toRealPath();
        Path first = Files.createDirectory(root.resolve("first"));
        Path second = Files.createDirectory(root.resolve("second"));
        Path link = root.resolve("link");
        Path inside = Files.writeString(first.resolve("marker.txt"), "first");
        Path outside = Files.writeString(second.resolve("marker.txt"), "second");

        try {
            Files.createSymbolicLink(link, first);
        } catch (UnsupportedOperationException | IOException | SecurityException exception) {
            assumeTrue(false, "Symbolic links are not available: " + exception.getClass().getSimpleName());
        }

        try (ApplicationService application = new ApplicationService(directory)) {
            application.addProject("project", link);

            assertEquals(
                    first.toRealPath().toString(), application.getConfiguration().projects().projects().get("project"));
        }

        Files.delete(link);
        Files.createSymbolicLink(link, second);

        try (ServerLifecycleService service = new ServerLifecycleService(directory)) {
            service.start(0);

            int port = service.localPort();

            assertEquals(
                    "first",
                    callTool(port, "read_file",
                            Map.of("projectName", "project", "filePath",
                                    inside.toString())).required("content").textValue());

            for (Path file : List.of(outside, link.resolve("marker.txt"))) {
                JsonNode denied = callToolResult(
                        port, "read_file", Map.of("projectName", "project", "filePath", file.toString()));

                assertTrue(denied.required("isError").booleanValue());
                assertFalse(denied.toString().contains("second"));
            }
        }
    }

    @Test
    void shouldClearActiveConfigurationWhenSavedRootChangesOnRestart() throws Exception {
        Path directory = prepareConfiguration();
        Path project = tempDir.toRealPath().resolve("project");
        Path file = directory.resolve("projects.json");
        ProjectConfigurationStore store = new ProjectConfigurationStore(file);
        ProjectConfiguration original = store.load();

        try (ServerLifecycleService service = new ServerLifecycleService(directory)) {
            service.start(0);

            int port = service.localPort();

            store.save(new ProjectConfiguration(Map.of("project", project.resolve(".").toString())));

            String saved = Files.readString(file);

            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> service.restart(port));

            assertTrue(exception.getMessage().contains("'project'"));
            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertEquals(saved, Files.readString(file));

            store.save(original);

            service.start(port);

            assertEquals(ServerState.RUNNING, service.getState());
            assertEquals(original, service.getActiveConfiguration().orElseThrow().projects());
        }
    }

    @Test
    void shouldFailRestartWhenConfigurationIsInvalid() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            int port = service.localPort();

            Files.writeString(configurationDirectory.resolve("policy.json"), "{");

            assertThrows(IOException.class, () -> service.restart(port));

            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());

            Files.writeString(configurationDirectory.resolve("policy.json"), EMPTY_POLICY);

            service.start(port);

            assertEquals(ServerState.RUNNING, service.getState());
            assertEquals(port, service.localPort());
        }
    }

    @Test
    void shouldAllowOnlyOneConcurrentStart() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory);
                ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Future<Boolean> first = executor.submit(() -> startConcurrently(service, ready, start));
            Future<Boolean> second = executor.submit(() -> startConcurrently(service, ready, start));

            try {
                assertTrue(ready.await(5, TimeUnit.SECONDS));
            } finally {
                start.countDown();
            }

            boolean firstStarted = first.get(10, TimeUnit.SECONDS);

            boolean secondStarted = second.get(10, TimeUnit.SECONDS);

            assertTrue(firstStarted ^ secondStarted);

            assertEquals(ServerState.RUNNING, service.getState());

            assertTrue(service.localPort() > 0);
        }
    }

    @Test
    void shouldReleaseJoinAfterServerStop() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory);
                ExecutorService executor = Executors.newFixedThreadPool(2)) {
            service.start(0);

            CountDownLatch ready = new CountDownLatch(1);

            Future<Void> joined = executor.submit(() -> {
                ready.countDown();
                service.join();
                return null;
            });

            try {
                assertTrue(ready.await(5, TimeUnit.SECONDS));

                assertThrows(TimeoutException.class, () -> joined.get(200, TimeUnit.MILLISECONDS));

                Future<Void> stopped = executor.submit(() -> {
                    service.stop();
                    return null;
                });

                try {
                    stopped.get(10, TimeUnit.SECONDS);

                    joined.get(10, TimeUnit.SECONDS);

                    assertEquals(ServerState.STOPPED, service.getState());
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

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            port = service.localPort();

            assertTrue(port > 0);
        }

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(port);

            assertEquals(ServerState.RUNNING, service.getState());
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
                configurationDirectory.toString()).redirectErrorStream(true).redirectOutput(output.toFile()).start();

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
    void shouldPublishActiveConfigurationOnlyAfterSuccessfulStart() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            assertTrue(service.getActiveConfiguration().isEmpty());

            service.start(0);

            ApplicationConfiguration active = service.getActiveConfiguration().orElseThrow();

            ProjectConfigurationStore store =
                    new ProjectConfigurationStore(configurationDirectory.resolve("projects.json"));

            assertEquals(store.load(), active.projects());

            assertTrue(active.policy().global().fileNames().isEmpty());
            assertTrue(active.policy().projects().isEmpty());

            assertEquals(service.localPort(), active.settings().port());

            service.stop();

            assertTrue(service.getActiveConfiguration().isEmpty());
        }
    }

    @Test
    void shouldPreserveActiveConfigurationUntilRestart() throws Exception {
        Path configurationDirectory = prepareConfiguration();
        Path secondProject = Files.createDirectory(tempDir.toRealPath().resolve("second-project"));

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            int port = service.localPort();

            ApplicationConfiguration initial = service.getActiveConfiguration().orElseThrow();

            ProjectConfigurationStore store =
                    new ProjectConfigurationStore(configurationDirectory.resolve("projects.json"));

            ProjectConfiguration updatedProjects = new ProjectConfiguration(
                    Map.of(
                            "project",
                            initial.projects().projects().get("project"),
                            "second",
                            secondProject.toString()));

            store.save(updatedProjects);

            Files.writeString(
                    configurationDirectory.resolve("policy.json"),
                    EMPTY_POLICY.replace("\"fileNames\": []", "\"fileNames\": [\"secret.txt\"]"));

            assertEquals(initial, service.getActiveConfiguration().orElseThrow());

            service.restart(port);

            ApplicationConfiguration updated = service.getActiveConfiguration().orElseThrow();

            assertEquals(updatedProjects, updated.projects());
            assertEquals(List.of("secret.txt"), updated.policy().global().fileNames());
            assertEquals(port, updated.settings().port());
            assertEquals(1, initial.projects().projects().size());
            assertTrue(initial.policy().global().fileNames().isEmpty());
        }
    }

    @Test
    void shouldClearActiveConfigurationAfterFailedRestart() throws Exception {
        Path configurationDirectory = prepareConfiguration();

        try (ServerLifecycleService service = new ServerLifecycleService(configurationDirectory)) {
            service.start(0);

            int port = service.localPort();

            assertTrue(service.getActiveConfiguration().isPresent());

            Path policyFile = configurationDirectory.resolve("policy.json");

            Files.writeString(policyFile, "{");

            assertThrows(IOException.class, () -> service.restart(port));

            assertEquals(ServerState.FAILED, service.getState());
            assertEquals(-1, service.localPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            Files.writeString(policyFile, EMPTY_POLICY);

            service.start(port);

            assertEquals(ServerState.RUNNING, service.getState());
            assertTrue(service.getActiveConfiguration().isPresent());

            assertEquals(port, service.getActiveConfiguration().orElseThrow().settings().port());
        }
    }

    @Test
    void shouldReturnBothCaseSensitiveFilesOverHttp() throws Exception {
        Path configuration = prepareConfiguration();
        Path project = tempDir.toRealPath().resolve("project");
        Path first = Files.writeString(project.resolve("Marker.txt"), "alpha");
        Path second = project.resolve("marker.txt");

        assumeTrue(Files.notExists(second), "Case-sensitive directory required");

        Files.writeString(second, "beta");

        try (ServerLifecycleService service = new ServerLifecycleService(configuration)) {
            service.start(0);

            JsonNode paths = callTool(
                    service.localPort(), "search",
                    Map.of("projectName", "project", "fileName", "MARKER", "extension", "TXT")).required("paths");

            assertEquals(2, paths.size());
            assertEquals(first.toString(), paths.get(0).asText());
            assertEquals(second.toString(), paths.get(1).asText());

            assertBatchReads(service.localPort(), second, first, "beta", "alpha");
        }
    }

    @Test
    void shouldKeepCaseInsensitiveAliasesSeparateOverHttp() throws Exception {
        Path configuration = prepareConfiguration();
        Path project = tempDir.toRealPath().resolve("project");
        Path file = Files.writeString(project.resolve("Marker.txt"), "alpha");
        Path alias = project.resolve("marker.txt");

        assumeTrue(file.equals(alias) && Files.exists(alias), "Case-insensitive paths and aliases required");

        try (ServerLifecycleService service = new ServerLifecycleService(configuration)) {
            service.start(0);

            assertBatchReads(service.localPort(), alias, file, "alpha", "alpha");
        }
    }

    private static void assertBatchReads(
            int port, Path first, Path second, String firstContent, String secondContent) throws Exception {
        JsonNode files = callTool(port, "read_files",
                Map.of("projectName", "project", "filePaths", List.of(first.toString(),
                        second.toString()))).required("results");

        JsonNode ranges = callTool(
                port,
                "read_file_ranges",
                Map.of(
                        "projectName", "project",
                        "ranges", List.of(
                                Map.of("filePath", first.toString(), "startLine", 1, "endLine", 1),
                                Map.of("filePath", second.toString(), "startLine", 1, "endLine", 1))))
                .required("results");

        for (JsonNode results : List.of(files, ranges)) {
            assertEquals(2, results.size());
            assertEquals(first.toString(), results.get(0).required("filePath").asText());
            assertEquals(second.toString(), results.get(1).required("filePath").asText());
            assertEquals(firstContent, results.get(0).required("content").asText());
            assertEquals(secondContent, results.get(1).required("content").asText());
            assertTrue(results.get(0).required("error").isNull());
            assertTrue(results.get(1).required("error").isNull());
        }

        for (JsonNode range : ranges) {
            assertEquals(1, range.required("startLine").intValue());
            assertEquals(1, range.required("endLine").intValue());
        }
    }

    private static void assertDenied(int port, String toolName, Map<String, Object> arguments) throws Exception {
        JsonNode result = callToolResult(port, toolName, arguments);

        assertTrue(result.required("isError").booleanValue(), result::toPrettyString);
        assertFalse(result.hasNonNull("structuredContent"));

        String message = result.requiredAt("/content/0/text").textValue();

        assertTrue(
                List.of("Path is outside the registered project root",
                        "Unsafe project root redirection detected",
                        "Unable to read the requested file range",
                        "Access to the requested search scope is denied").contains(message),
                message);
        assertFalse(result.toString().contains("external marker"));
    }

    private Path prepareConfiguration() throws IOException {
        Path configurationDirectory = configurationDirectory();
        Path project = Files.createDirectories(tempDir.toRealPath().resolve("project"));

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(configurationDirectory.resolve("projects.json"));

        store.save(new ProjectConfiguration(Map.of("project", project.toString())));

        Files.writeString(configurationDirectory.resolve("policy.json"), EMPTY_POLICY);

        return configurationDirectory;
    }

    private Path configurationDirectory() throws IOException {
        return Files.createDirectories(tempDir.toRealPath().resolve("config"));
    }

    private static boolean startConcurrently(
            ServerLifecycleService service, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();

        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new TimeoutException("Concurrent start was not released");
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
            try (ServerLifecycleService service = new ServerLifecycleService(Path.of(args[0]))) {
                service.start(0);
                System.exit(0);
            }
        }
    }
}

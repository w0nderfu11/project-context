package io.github.w0nderfu11.projectcontext;

import io.github.w0nderfu11.projectcontext.core.ProjectContextApplication;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ProjectContextApplicationTest {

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
    void shouldStartServerOnConfiguredPort() throws Exception {
        int port = findAvailablePort();

        assertNotEquals(8765, port);

        prepareConfiguration(port);

        try (ApplicationProcess application = startApplication()) {

            awaitStartup(application, port);

            assertTrue(application.process.isAlive());

            try (Socket socket = new Socket()) {
                socket.connect(
                        new InetSocketAddress(HOST, port),
                        2000
                );

                assertTrue(socket.isConnected());
            }
        }
    }

    @Test
    void shouldRejectInvalidApplicationSettings()
            throws Exception {

        Path configurationDirectory =
                prepareConfiguration(0);

        Path settingsFile =
                configurationDirectory.resolve("settings.json");

        String original = Files.readString(settingsFile);

        try (ApplicationProcess application = startApplication()) {

            assertTrue(
                    application.process.waitFor(
                            20,
                            TimeUnit.SECONDS
                    ),
                    application::getOutput
            );

            String log = application.awaitOutput();

            assertNotEquals(
                    0,
                    application.process.exitValue(),
                    log
            );

            assertTrue(
                    log.contains("port must be between 1 and 65535"),
                    log
            );

            assertFalse(
                    log.contains("Server runtime started"),
                    log
            );

            assertEquals(
                    original,
                    Files.readString(settingsFile)
            );
        }
    }

    private Path prepareConfiguration(int port)
            throws IOException {

        Path directory = tempDir.toRealPath();

        Path configurationDirectory =
                Files.createDirectory(
                        directory.resolve("config")
                );

        Path project = Files.createDirectory(
                directory.resolve("project")
        );

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(
                        configurationDirectory.resolve("projects.json")
                );

        store.save(
                new ProjectConfiguration(
                        Map.of("project", project.toString())
                )
        );

        Files.writeString(
                configurationDirectory.resolve("policy.json"),
                EMPTY_POLICY
        );

        Files.writeString(
                configurationDirectory.resolve("settings.json"),
                """
                {
                  "port": %d
                }
                """.formatted(port)
        );

        return configurationDirectory;
    }

    private ApplicationProcess startApplication()
            throws IOException {

        Process process = new ProcessBuilder(
                ProcessHandle.current().info().command().orElseThrow(),
                "-cp",
                absoluteClassPath(),
                ProjectContextApplication.class.getName()
        )
                .directory(tempDir.toRealPath().toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.PIPE)
                .start();

        return new ApplicationProcess(process);
    }

    private String absoluteClassPath() {
        String classPath = System.getProperty(
                "surefire.test.class.path",
                System.getProperty("java.class.path")
        );

        return Arrays.stream(
                        classPath.split(
                                Pattern.quote(File.pathSeparator)
                        )
                )
                .map(entry -> Path.of(entry)
                        .toAbsolutePath()
                        .normalize()
                        .toString())
                .collect(
                        Collectors.joining(File.pathSeparator)
                );
    }

    private int findAvailablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(
                0,
                1,
                InetAddress.getByName(HOST)
        )) {
            return socket.getLocalPort();
        }
    }

    private void awaitStartup(
            ApplicationProcess application,
            int port
    ) throws Exception {

        String expected =
                "Server runtime started on " + HOST + ":" + port;

        long deadline = System.nanoTime()
                + TimeUnit.SECONDS.toNanos(20);

        while (System.nanoTime() < deadline) {

            if (application.getOutput().contains(expected)) {
                return;
            }

            if (application.process.waitFor(
                    100,
                    TimeUnit.MILLISECONDS
            )) {
                application.awaitOutput();
                break;
            }

            if (application.outputReader.isDone()) {
                application.awaitOutput();
            }
        }

        fail(
                "Application did not start on the configured port:\n"
                        + application.getOutput()
        );
    }

    private static final class ApplicationProcess
            implements AutoCloseable {

        private final Process process;
        private final StringBuffer output = new StringBuffer();
        private final FutureTask<Void> outputReader;

        private ApplicationProcess(Process process) {
            this.process = process;

            this.outputReader = new FutureTask<>(() -> {

                try (BufferedReader reader =
                             process.inputReader(
                                     StandardCharsets.UTF_8
                             )) {

                    String line;

                    while ((line = reader.readLine()) != null) {
                        output.append(line).append('\n');
                    }
                }

                return null;
            });

            Thread.ofPlatform()
                    .name("application-test-output-reader")
                    .daemon()
                    .start(outputReader);
        }

        private String getOutput() {
            return output.toString();
        }

        private String awaitOutput() throws Exception {
            outputReader.get(5, TimeUnit.SECONDS);
            return getOutput();
        }

        @Override
        public void close() throws Exception {
            try {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }

                assertTrue(
                        process.waitFor(5, TimeUnit.SECONDS),
                        "Application process did not terminate"
                );

                awaitOutput();

            } finally {
                outputReader.cancel(true);
                process.getOutputStream().close();
            }
        }
    }
}
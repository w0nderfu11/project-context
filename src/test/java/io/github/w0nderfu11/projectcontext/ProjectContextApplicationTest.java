package io.github.w0nderfu11.projectcontext;

import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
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

        Path output = tempDir.resolve("application.log");

        Process process = startApplication(output);

        try {
            awaitStartup(process, output, port);

            assertTrue(process.isAlive());

            try (Socket socket = new Socket()) {
                socket.connect(
                        new InetSocketAddress(HOST, port),
                        2000
                );

                assertTrue(socket.isConnected());
            }
        } finally {
            stopProcess(process);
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

        Path output = tempDir.resolve("application.log");

        Process process = startApplication(output);

        try {
            assertTrue(
                    process.waitFor(20, TimeUnit.SECONDS)
            );

            String log = Files.readString(output);

            assertNotEquals(0, process.exitValue(), log);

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
        } finally {
            stopProcess(process);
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

    private Process startApplication(Path output)
            throws IOException {

        return new ProcessBuilder(
                ProcessHandle.current().info().command().orElseThrow(),
                "-cp",
                absoluteClassPath(),
                ProjectContextApplication.class.getName()
        )
                .directory(tempDir.toRealPath().toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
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
            Process process,
            Path output,
            int port
    ) throws Exception {

        String expected =
                "Server runtime started on " + HOST + ":" + port;

        long deadline = System.nanoTime()
                + TimeUnit.SECONDS.toNanos(20);

        while (System.nanoTime() < deadline) {
            String log = Files.readString(output);

            if (log.contains(expected)) {
                return;
            }

            if (process.waitFor(100, TimeUnit.MILLISECONDS)) {
                break;
            }
        }

        fail(
                "Application did not start on the configured port:\n"
                        + Files.readString(output)
        );
    }

    private void stopProcess(Process process)
            throws InterruptedException {

        if (process.isAlive()) {
            process.destroyForcibly();

            assertTrue(
                    process.waitFor(5, TimeUnit.SECONDS)
            );
        }
    }
}
package io.github.w0nderfu11.projectcontext.gui;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

class ProjectContextGuiApplicationTest {
    private static final String HOST = "127.0.0.1";

    @TempDir
    Path tempDir;

    @Test
    void shouldInitializeApplicationWithoutStartingServer() throws Exception {
        ProjectContextGuiApplication application = new ProjectContextGuiApplication(configurationDirectory());

        application.init();

        try {
            assertNull(application.getInitializationError());

            ApplicationService service = application.getApplicationService();

            assertNotNull(service);
            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
        } finally {
            application.stop();
        }
    }

    @Test
    void shouldCaptureInitializationErrorWhenPolicyIsMissing() throws Exception {
        Path directory = configurationDirectory();

        try (ApplicationService service = new ApplicationService(directory)) {
            service.addProject("project", createProject());
        }

        Path policyFile = directory.resolve("policy.json");

        Files.delete(policyFile);

        ProjectContextGuiApplication application = new ProjectContextGuiApplication(directory);

        application.init();

        try {
            assertInstanceOf(IOException.class, application.getInitializationError());

            assertNull(application.getApplicationService());
            assertFalse(Files.exists(policyFile));
        } finally {
            assertDoesNotThrow(application::stop);
        }
    }

    @Test
    void shouldStopRunningServerOnApplicationShutdown() throws Exception {
        ProjectContextGuiApplication application = new ProjectContextGuiApplication(configurationDirectory());

        application.init();

        ApplicationService service = application.getApplicationService();

        try {
            assertNull(application.getInitializationError());
            assertNotNull(service);

            service.addProject("project", createProject());

            int port = availablePort();

            service.updatePort(port);
            service.startServer();

            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(port, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isPresent());
        } finally {
            application.stop();
        }

        assertEquals(ServerState.STOPPED, service.getServerState());
        assertEquals(-1, service.getLocalPort());
        assertTrue(service.getActiveConfiguration().isEmpty());
    }

    @Test
    @EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
    @ExtendWith(JavaFxTestSupport.class)
    void shouldWaitForBackgroundOperationBeforeClosingServer() throws Exception {
        ProjectContextGuiApplication application = new ProjectContextGuiApplication(configurationDirectory());

        application.init();

        ApplicationService service = application.getApplicationService();
        BackgroundOperationService backgroundService = application.getBackgroundOperationService();
        CountDownLatch operationStarted = new CountDownLatch(1);
        CountDownLatch releaseOperation = new CountDownLatch(1);
        CountDownLatch shutdownStarted = new CountDownLatch(1);
        AtomicBoolean serverStarted = new AtomicBoolean();

        try {
            assertNull(application.getInitializationError());
            assertNotNull(service);
            assertNotNull(backgroundService);

            service.addProject("project", createProject());
            service.updatePort(availablePort());

            try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
                Future<Void> shutdown;

                try {
                    assertTrue(runOnFxThread(() -> backgroundService.execute(
                                    () -> {
                                        operationStarted.countDown();

                                        if (!releaseOperation.await(10, TimeUnit.SECONDS)) {
                                            throw new IllegalStateException("Operation was not released");
                                        }

                                        service.startServer();

                                        serverStarted.set(service.getServerState() == ServerState.RUNNING);

                                        return null;
                                    },
                                    value -> {},
                                    exception -> {})));

                    assertTrue(operationStarted.await(5, TimeUnit.SECONDS));

                    shutdown = executor.submit(() -> {
                        shutdownStarted.countDown();
                        application.stop();
                        return null;
                    });

                    assertTrue(shutdownStarted.await(5, TimeUnit.SECONDS));

                    assertThrows(TimeoutException.class, () -> shutdown.get(200, TimeUnit.MILLISECONDS));

                    assertFalse(serverStarted.get());
                } finally {
                    releaseOperation.countDown();
                }

                shutdown.get(15, TimeUnit.SECONDS);
            }

            assertTrue(serverStarted.get());
            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
            assertTrue(backgroundService.awaitTermination(5, TimeUnit.SECONDS));

            assertFalse(runOnFxThread(backgroundService::isBusy));
        } finally {
            application.stop();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
    @ExtendWith(JavaFxTestSupport.class)
    void shouldFinishShutdownAfterUnresponsiveOperationIsReleased() throws Exception {
        Path directory = configurationDirectory();
        ProjectContextGuiApplication application = new ProjectContextGuiApplication(directory, 50, 300);

        application.init();

        ApplicationService service = application.getApplicationService();
        BackgroundOperationService background = application.getBackgroundOperationService();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean callback = new AtomicBoolean();

        int port = availablePort();
        Path projects = directory.resolve("projects.json");
        Path policy = directory.resolve("policy.json");
        Path settings = directory.resolve("settings.json");

        try {
            service.addProject("project", createProject());
            service.updatePort(port);
            service.startServer();

            byte[] originalProjects = Files.readAllBytes(projects);
            byte[] originalPolicy = Files.readAllBytes(policy);
            byte[] originalSettings = Files.readAllBytes(settings);

            assertTrue(runOnFxThread(() -> background.execute(
                    () -> {
                        started.countDown();

                        try {
                            return release.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException exception) {
                            interrupted.countDown();
                            return release.await(10, TimeUnit.SECONDS);
                        }
                    },
                    value -> callback.set(true),
                    exception -> callback.set(true),
                    true)));

            assertTrue(started.await(5, TimeUnit.SECONDS));

            runOnFxThread(() -> {
                assertThrows(TimeoutException.class, application::stop);
                assertFalse(background.execute(() -> null, value -> {}, exception -> {}));
                return null;
            });

            assertTrue(interrupted.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, application::stop);
            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(port, service.getLocalPort());

            release.countDown();

            assertTrue(background.awaitTermination(5, TimeUnit.SECONDS));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);

            while (service.getServerState() != ServerState.STOPPED && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }

            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertFalse(runOnFxThread(background::isBusy));
            assertFalse(callback.get());

            try (ServerSocket socket = new ServerSocket(port, 1, InetAddress.getByName(HOST))) {
                assertEquals(port, socket.getLocalPort());
            }

            assertArrayEquals(originalProjects, Files.readAllBytes(projects));
            assertArrayEquals(originalPolicy, Files.readAllBytes(policy));
            assertArrayEquals(originalSettings, Files.readAllBytes(settings));
        } finally {
            release.countDown();
            application.stop();
        }
    }

    @Test
    void shouldBoundWaitingForApplicationLockAndPreserveInterruptStatus() throws Exception {
        ProjectContextGuiApplication application = new ProjectContextGuiApplication(configurationDirectory(), 50, 250);

        application.init();

        try {
            synchronized (application.getApplicationService()) {
                assertThrows(TimeoutException.class, application::stop);

                Thread.currentThread().interrupt();

                try {
                    assertThrows(InterruptedException.class, application::stop);
                    assertTrue(Thread.currentThread().isInterrupted());
                } finally {
                    Thread.interrupted();
                }
            }
        } finally {
            application.stop();
        }

        assertDoesNotThrow(application::stop);
    }

    private Path configurationDirectory() throws IOException {
        return tempDir.toRealPath().resolve("config");
    }

    private Path createProject() throws IOException {
        return Files.createDirectory(tempDir.toRealPath().resolve("project"));
    }

    private int availablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(HOST))) {
            return socket.getLocalPort();
        }
    }
}
